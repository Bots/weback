/*
 * ksu_regrant: re-apply KernelSU app root grants after a soft reboot.
 *
 * After `ksud soft-reboot` the KernelSU module stays loaded but the
 * in-kernel uid policy is empty; /data/adb/ksu/.allowlist (the module's
 * own persistent copy) is intact and nothing replays it (ksud in this
 * setup has no allowlist code).  The KernelSU manager fixes a grant by
 * re-issuing KSU_IOCTL_SET_APP_PROFILE; this helper does the same from a
 * root shell:
 *
 *   1. obtain a KSU driver fd (reboot-magic hook, same as the endgame
 *      GRANT_ROOT path; /dev/ksu as a fallback for forks that expose it)
 *   2. read every struct app_profile record from /data/adb/ksu/.allowlist
 *   3. drop to the manager appid (SET_APP_PROFILE is manager-only in the
 *      KernelSU supercall permission model; is_manager() is a pure uid
 *      check) and issue SET_APP_PROFILE for each record
 *
 * Run as root (uid 0), e.g. `su -c /data/local/tmp/weback/assets/ksu_regrant`.
 *
 * Protocol (parsed by the app):
 *   GRANT_TOTAL=<n>          records read from the allowlist
 *   GRANT_APPLIED=<uid>      one line per successful set
 *   GRANT_FAILED=<uid>:<rc>  one line per failure
 *   GRANT_VERIFIED=<uid>     UID_GRANTED_ROOT confirms the grant
 *   GRANT_DONE applied=<m> failed=<k>
 *   GRANT_FAIL=<reason>      fatal: no driver fd / bad allowlist
 */
#define _GNU_SOURCE
#include <errno.h>
#include <fcntl.h>
#include <stdint.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <sys/ioctl.h>
#include <sys/syscall.h>
#include <sys/types.h>
#include <unistd.h>

/* ------------------------------------------------------------- UAPI layout */
/* Mirrors KernelSU uapi/app_profile.h + uapi/supercall.h (UAPI version 7,
 * KSU_APP_PROFILE_VER 4).  Keep byte-identical to the kernel definitions:
 * the SET_APP_PROFILE ioctl number encodes sizeof(struct app_profile). */

#define KSU_APP_PROFILE_VER 4
#define KSU_MAX_PACKAGE_NAME 256
#define KSU_MAX_GROUPS 32
#define KSU_SELINUX_DOMAIN 64
#define FLAG_KSU_NO_NEW_PRIVS (1ULL << 0)

struct root_profile {
    int32_t uid;
    int32_t gid;

    uint32_t groups_count;
    int32_t groups[KSU_MAX_GROUPS];

    struct {
        uint64_t effective;
        uint64_t permitted;
        uint64_t inheritable;
    } capabilities;

    char selinux_domain[KSU_SELINUX_DOMAIN];

    int32_t namespaces;

    uint64_t flags;
};

struct non_root_profile {
    uint8_t umount_modules;
};

struct app_profile {
    uint32_t version;
    char key[KSU_MAX_PACKAGE_NAME];
    int32_t curr_uid;
    uint8_t allow_su;

    union {
        struct {
            uint8_t use_default;
            char template_name[KSU_MAX_PACKAGE_NAME];

            struct root_profile profile;
        } rp_config;

        struct {
            uint8_t use_default;

            struct non_root_profile profile;
        } nrp_config;
    };
};

/* Kernel bool is 1 byte and arm64 is LP64: the layout must match the
 * kernel's exactly or the ioctl numbers will not match. */
_Static_assert(sizeof(struct root_profile) == 248, "root_profile layout drift");
_Static_assert(sizeof(struct app_profile) == 784, "app_profile layout drift");

/* _IOC on asm-generic/arm64: dir<<30 | size<<16 | type<<8 | nr. */
#define KSU_IOC(dir, nr, size) \
    (((dir) << 30) | (((size) & 0x3fffu) << 16) | ((('K') & 0xffu) << 8) | ((nr) & 0xffu))
#define KSU_IOC_WRITE 1u
#define KSU_IOC_READ 2u
#define KSU_IOC_RDWR (KSU_IOC_READ | KSU_IOC_WRITE)

#define KSU_IOCTL_GRANT_ROOT KSU_IOC(0u, 1, 0)
struct ksu_get_info_cmd {
    uint32_t version;
    uint32_t flags;
    uint32_t features;
    uint32_t uapi_version;
};
#define KSU_IOCTL_GET_INFO KSU_IOC(KSU_IOC_READ, 2, sizeof(struct ksu_get_info_cmd))
struct ksu_report_event_cmd {
    uint32_t event;
};
#define KSU_IOCTL_REPORT_EVENT ((KSU_IOC_WRITE << 30) | (3u) | (('K' & 0xffu) << 8))
struct ksu_uid_granted_root_cmd {
    uint32_t uid;
    uint8_t granted;
};
#define KSU_IOCTL_UID_GRANTED_ROOT KSU_IOC(KSU_IOC_RDWR, 8, 0)
struct ksu_get_manager_appid_cmd {
    uint32_t appid;
};
#define KSU_IOCTL_GET_MANAGER_APPID KSU_IOC(KSU_IOC_READ, 10, 0)
struct ksu_set_app_profile_cmd {
    struct app_profile profile;
};
#define KSU_IOCTL_SET_APP_PROFILE KSU_IOC(KSU_IOC_WRITE, 12, sizeof(struct ksu_set_app_profile_cmd))

#define EVENT_POST_FS_DATA 1u

/* /data/adb/ksu/.allowlist: u32 magic, u32 version, N records. */
#define KERNEL_SU_ALLOWLIST "/data/adb/ksu/.allowlist"
#define ALLOWLIST_MAGIC 0x7f4b5355u
/* Pre-v4 records (no root_profile.flags); the kernel migrates on load. */
#define APP_PROFILE_SIZE_PRE_V4 776

#define KSU_INSTALL_MAGIC1 0xdeadbeefu
#define KSU_INSTALL_MAGIC2 0xcafebabeu

#define KSU_INVALID_APPID 0xffffffffu

/* ------------------------------------------------------------------- main */

static int ksu_driver_fd(void)
{
    int fd = -1;

    errno = 0;
    syscall(SYS_reboot, KSU_INSTALL_MAGIC1, KSU_INSTALL_MAGIC2, 0, &fd);
    /* The kprobe installs the fd before the syscall body rejects the
     * reboot (uid 2000 lacks CAP_SYS_BOOT), so trust fd, not rc. */
    if (fd >= 0)
        return fd;
    fd = open("/dev/ksu", O_RDWR | O_CLOEXEC);
    return fd;
}

static int read_allowlist(struct app_profile **out, size_t *out_n)
{
    FILE *f = fopen(KERNEL_SU_ALLOWLIST, "rb");
    uint32_t magic = 0, version = 0;
    size_t record, bytes, n, i;
    struct app_profile *profiles;

    if (!f)
        return -1;
    if (fread(&magic, sizeof(magic), 1, f) != 1 || magic != ALLOWLIST_MAGIC) {
        fclose(f);
        return -1;
    }
    if (fread(&version, sizeof(version), 1, f) != 1 ||
        version < 2 || version > KSU_APP_PROFILE_VER) {
        fclose(f);
        return -1;
    }
    record = version < KSU_APP_PROFILE_VER ? APP_PROFILE_SIZE_PRE_V4
                                           : sizeof(struct app_profile);
    fseek(f, 0, SEEK_END);
    bytes = (size_t)ftell(f);
    fseek(f, 8, SEEK_SET);
    if (bytes < 8 || record == 0) {
        fclose(f);
        return -1;
    }
    n = (bytes - 8) / record;
    if (n == 0) {
        fclose(f);
        *out = NULL;
        *out_n = 0;
        return 0;
    }
    profiles = calloc(n, sizeof(struct app_profile));
    if (!profiles) {
        fclose(f);
        return -1;
    }
    for (i = 0; i < n; i++) {
        if (fread(&profiles[i], record, 1, f) != 1) {
            n = i;
            break;
        }
        if (version < KSU_APP_PROFILE_VER) {
            /* Kernel migrate_profile: v3 sets NO_NEW_PRIVS on root
             * profiles; v2 also renames the su domain. */
            profiles[i].version = KSU_APP_PROFILE_VER;
            if (profiles[i].allow_su) {
                profiles[i].rp_config.profile.flags = FLAG_KSU_NO_NEW_PRIVS;
                if (version == 2 &&
                    strncmp(profiles[i].rp_config.profile.selinux_domain,
                            "u:r:su:s0", KSU_SELINUX_DOMAIN) == 0) {
                    snprintf(profiles[i].rp_config.profile.selinux_domain,
                             KSU_SELINUX_DOMAIN, "%s", "u:r:ksu:s0");
                }
            }
        }
    }
    fclose(f);
    *out = profiles;
    *out_n = n;
    return 0;
}

int main(void)
{
    struct app_profile *profiles = NULL;
    size_t n = 0, i;
    struct ksu_get_manager_appid_cmd mgr = { 0, };
    int fd, have_mgr = 0, applied = 0, failed = 0;

    if (read_allowlist(&profiles, &n) != 0) {
        printf("GRANT_FAIL=allowlist\n");
        fflush(stdout);
        return 1;
    }
    printf("GRANT_TOTAL=%zu\n", n);
    fflush(stdout);

    fd = ksu_driver_fd();
    if (fd < 0) {
        printf("GRANT_FAIL=no_driver\n");
        fflush(stdout);
        return 1;
    }

    /* Belt and braces: a fork whose post-fs-data hook is not one-shot may
     * reload the allowlist itself.  Root-only ioctl, harmless no-op in
     * mainline when the module late-loaded. */
    {
        struct ksu_report_event_cmd ev = { EVENT_POST_FS_DATA, };

        (void)ioctl(fd, KSU_IOCTL_REPORT_EVENT, &ev);
    }

    if (ioctl(fd, KSU_IOCTL_GET_MANAGER_APPID, &mgr) == 0 &&
        mgr.appid != KSU_INVALID_APPID && mgr.appid != 0) {
        have_mgr = 1;
        printf("[ksu] manager appid=%u\n", mgr.appid);
        /* SET_APP_PROFILE is manager-only; is_manager() compares
         * current_uid() % 100000, so borrow the manager identity for the
         * ioctls (keep saved root to restore afterwards). */
        if (setresuid(mgr.appid, mgr.appid, 0) != 0) {
            printf("[ksu] setresuid(%u) failed errno=%d; trying as root\n",
                   mgr.appid, errno);
            have_mgr = 0;
        }
    }

    for (i = 0; i < n; i++) {
        struct ksu_set_app_profile_cmd cmd;
        struct ksu_uid_granted_root_cmd chk;
        int32_t uid = profiles[i].curr_uid;

        memset(&cmd, 0, sizeof(cmd));
        cmd.profile = profiles[i];
        if (ioctl(fd, KSU_IOCTL_SET_APP_PROFILE, &cmd) == 0) {
            applied++;
            printf("GRANT_APPLIED=%d\n", uid);
            memset(&chk, 0, sizeof(chk));
            chk.uid = (uint32_t)uid;
            if (ioctl(fd, KSU_IOCTL_UID_GRANTED_ROOT, &chk) == 0 && chk.granted)
                printf("GRANT_VERIFIED=%d\n", uid);
        } else {
            failed++;
            printf("GRANT_FAILED=%d:%d\n", uid, errno);
        }
        fflush(stdout);
    }
    if (have_mgr)
        (void)setresuid(0, 0, 0);
    close(fd);
    free(profiles);
    printf("GRANT_DONE applied=%d failed=%d\n", applied, failed);
    fflush(stdout);
    return failed == 0 ? 0 : 1;
}
