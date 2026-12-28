/*
 * ksu_regrant: re-apply KernelSU app root grants after a soft reboot.
 *
 * After a soft reboot the in-kernel uid policy is gone and the module's
 * own persistent copy at /data/adb/ksu/.allowlist may not exist at all
 * (forks like the OneSU samsung build never write it).  So the helper
 * works from a snapshot WeBack takes itself, while root is still live:
 *
 *   ksu_regrant --snapshot
 *     1. obtain a KSU driver fd (reboot-magic hook, same as the endgame
 *        GRANT_ROOT path; /dev/ksu as a fallback for forks that expose it)
 *     2. enumerate granted uids with KSU_IOCTL_GET_ALLOW_LIST
 *     3. read each uid's struct app_profile with GET_APP_PROFILE (drop to
 *        the manager appid: the ioctl is manager-only in the KernelSU
 *        supercall permission model; is_manager() is a pure uid check)
 *     4. write the allow_su records to SNAPSHOT_PATH
 *
 *   ksu_regrant          (re-apply)
 *     1. load the snapshot; fall back to /data/adb/ksu/.allowlist for
 *        setups where the module does persist it
 *     2. drop to the manager appid and issue SET_APP_PROFILE per record
 *
 * Run as root (uid 0), e.g. `su -c /data/local/tmp/weback/assets/ksu_regrant`.
 *
 * Protocol (parsed by the app):
 *   SNAPSHOT_TOTAL=<n>       profiles saved by --snapshot
 *   SNAPSHOT_FAIL=<reason>   fatal: no driver fd / io / no manager
 *   GRANT_TOTAL=<n>          records loaded for re-apply
 *   GRANT_APPLIED=<uid>      one line per successful set
 *   GRANT_FAILED=<uid>:<rc>  one line per failure
 *   GRANT_VERIFIED=<uid>     UID_GRANTED_ROOT confirms the grant
 *   GRANT_DONE applied=<m> failed=<k>
 *   GRANT_FAIL=<reason>      fatal: no driver fd / corrupt source
 */
#define _GNU_SOURCE
#include <errno.h>
#include <fcntl.h>
#include <stdint.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <sys/file.h>
#include <sys/ioctl.h>
#include <sys/stat.h>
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
/* Deprecated cmd 6 layout: the handler writes uids[0..127] at offset 0
 * and the u32 count at offset 512; the ioctl number carries size 0. */
struct ksu_get_allow_list_cmd {
    uint32_t uids[128];
    uint32_t count;
    uint8_t allow;
};
#define KSU_IOCTL_GET_ALLOW_LIST KSU_IOC(KSU_IOC_RDWR, 6, 0)
/* New cmd 6 layout: 4-byte header (count, total_count) followed by the
 * uid array; the ioctl number carries the header size (4). */
struct ksu_new_get_allow_list_cmd {
    uint16_t count;
    uint16_t total_count;
    uint32_t uids[128];
};
#define KSU_IOCTL_NEW_GET_ALLOW_LIST KSU_IOC(KSU_IOC_RDWR, 6, 4)
struct ksu_uid_granted_root_cmd {
    uint32_t uid;
    uint8_t granted;
};
#define KSU_IOCTL_UID_GRANTED_ROOT KSU_IOC(KSU_IOC_RDWR, 8, 0)
struct ksu_get_manager_appid_cmd {
    uint32_t appid;
};
#define KSU_IOCTL_GET_MANAGER_APPID KSU_IOC(KSU_IOC_READ, 10, 0)
struct ksu_get_app_profile_cmd {
    struct app_profile profile;
};
#define KSU_IOCTL_GET_APP_PROFILE KSU_IOC(KSU_IOC_RDWR, 11, sizeof(struct ksu_get_app_profile_cmd))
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

/* WeBack snapshot: u32 magic, u32 version, u32 count, N app_profile. */
#ifndef RootRunner_WORK
#define RootRunner_WORK "/data/local/tmp/weback"
#endif
#define SNAPSHOT_PATH RootRunner_WORK "/grants.bin"
#define SNAPSHOT_MAGIC 0x57424752u /* "WBGR" */
#define SNAPSHOT_VERSION 1u

#define KSU_INSTALL_MAGIC1 0xdeadbeefu
#define KSU_INSTALL_MAGIC2 0xcafebabeu

#define KSU_INVALID_APPID 0xffffffffu

#define SNAPSHOT_MAX 256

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

/* Drop to the manager identity for the manager-only ioctls.  Returns the
 * manager appid or 0 when there is none / the drop failed. */
static uint32_t become_manager(int fd, int verbose)
{
    struct ksu_get_manager_appid_cmd mgr = { 0, };

    if (ioctl(fd, KSU_IOCTL_GET_MANAGER_APPID, &mgr) != 0 ||
        mgr.appid == KSU_INVALID_APPID || mgr.appid == 0)
        return 0;
    if (verbose)
        printf("[ksu] manager appid=%u\n", mgr.appid);
    /* SET/GET_APP_PROFILE are manager-only; is_manager() compares
     * current_uid() % 100000, so borrow the manager identity for the
     * ioctls (keep saved root to restore afterwards). */
    if (setresuid(mgr.appid, mgr.appid, 0) != 0) {
        if (verbose)
            printf("[ksu] setresuid(%u) failed errno=%d; trying as root\n",
                   mgr.appid, errno);
        return 0;
    }
    return mgr.appid;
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

static int snapshot_write(const struct app_profile *p, size_t n)
{
    char tmp[] = SNAPSHOT_PATH ".tmp";
    FILE *f = fopen(tmp, "wb");
    uint32_t hdr[3] = { SNAPSHOT_MAGIC, SNAPSHOT_VERSION, (uint32_t)n };
    size_t i;

    if (!f)
        return -1;
    if (fwrite(hdr, sizeof(hdr), 1, f) != 1) {
        fclose(f);
        unlink(tmp);
        return -1;
    }
    for (i = 0; i < n; i++) {
        if (fwrite(&p[i], sizeof(p[i]), 1, f) != 1) {
            fclose(f);
            unlink(tmp);
            return -1;
        }
    }
    if (fclose(f) != 0 || rename(tmp, SNAPSHOT_PATH) != 0) {
        unlink(tmp);
        return -1;
    }
    return 0;
}

/* Candidate uids to probe: every installed package plus shell.  The
 * GET_ALLOW_LIST ioctls are avoided on purpose: this fork's cmd 6
 * handler ramdumped the kernel (seen twice on device). */
#define PACKAGES_LIST "/data/system/packages.list"

static int collect_candidate_uids(uint32_t *uids, int max)
{
    FILE *f = fopen(PACKAGES_LIST, "r");
    char line[512];
    int n = 0;

    if (n < max)
        uids[n++] = 2000; /* shell: granted by ROOT NOW */
    if (!f)
        return n;
    while (n < max && fgets(line, sizeof(line), f)) {
        char *sp = strchr(line, ' ');
        char *end;
        long uid;

        if (!sp)
            continue;
        uid = strtol(sp + 1, &end, 10);
        if (end == sp + 1 || uid <= 0 || uid > 99999)
            continue;
        /* one entry per appid: skip duplicates of an already-listed uid */
        {
            int dup = 0, k;

            for (k = 0; k < n; k++) {
                if ((int)(uids[k] % 100000) == (int)(uid % 100000)) {
                    dup = 1;
                    break;
                }
            }
            if (dup)
                continue;
        }
        uids[n++] = (uint32_t)uid;
    }
    fclose(f);
    return n;
}

static int snapshot_run(void)
{
    struct app_profile *profiles;
    uint32_t *uids;
    int fd, have_mgr = 0, i, total = 0, n = 0;

    /* Step trace goes to stdout; run redirected to a file so a kernel
     * panic mid-ioctl still leaves the last completed step on disk. */
#define SNAPSHOT_STEP(s)                \
    do {                                \
        printf("SNAPSHOT_STEP=%s\n", s);\
        fflush(stdout);                 \
    } while (0)

    fd = ksu_driver_fd();
    if (fd < 0) {
        printf("SNAPSHOT_FAIL=no_driver\n");
        fflush(stdout);
        return 1;
    }
    SNAPSHOT_STEP("fd");
    if (become_manager(fd, 1) != 0)
        have_mgr = 1;
    if (!have_mgr) {
        printf("SNAPSHOT_FAIL=no_manager\n");
        fflush(stdout);
        close(fd);
        return 1;
    }
    SNAPSHOT_STEP("manager");
    uids = calloc(SNAPSHOT_MAX, sizeof(*uids));
    profiles = calloc(SNAPSHOT_MAX, sizeof(*profiles));
    if (!uids || !profiles) {
        printf("SNAPSHOT_FAIL=oom\n");
        fflush(stdout);
        free(uids);
        free(profiles);
        (void)setresuid(0, 0, 0);
        close(fd);
        return 1;
    }
    total = collect_candidate_uids(uids, SNAPSHOT_MAX);
    printf("SNAPSHOT_UIDS=%d\n", total);
    fflush(stdout);
    SNAPSHOT_STEP("candidates");
    for (i = 0; i < total; i++) {
        struct ksu_get_app_profile_cmd cmd;

        memset(&cmd, 0, sizeof(cmd));
        cmd.profile.curr_uid = (int32_t)uids[i];
        if (ioctl(fd, KSU_IOCTL_GET_APP_PROFILE, &cmd) != 0)
            continue;
        if (!cmd.profile.allow_su)
            continue;
        cmd.profile.version = KSU_APP_PROFILE_VER;
        profiles[n++] = cmd.profile;
        printf("SNAPSHOT_PROFILE=%u\n", uids[i]);
        fflush(stdout);
    }
    (void)setresuid(0, 0, 0);
    close(fd);
    SNAPSHOT_STEP("read_profiles");
    if (snapshot_write(profiles, (size_t)n) != 0) {
        printf("SNAPSHOT_FAIL=write errno=%d\n", errno);
        fflush(stdout);
        free(uids);
        free(profiles);
        return 1;
    }
    printf("SNAPSHOT_TOTAL=%d\n", n);
    printf("SNAPSHOT_DONE\n");
    fflush(stdout);
    free(uids);
    free(profiles);
    return 0;
#undef SNAPSHOT_STEP
}

/* Load profiles to replay: the WeBack snapshot first, the module's own
 * .allowlist as a fallback for forks that maintain it.  *src says which. */
static int load_profiles(struct app_profile **out, size_t *out_n, const char **src)
{
    FILE *f = fopen(SNAPSHOT_PATH, "rb");
    uint32_t magic = 0, version = 0, count = 0, i;
    struct app_profile *profiles;

    *src = NULL;
    *out = NULL;
    *out_n = 0;
    if (f) {
        if (fread(&magic, sizeof(magic), 1, f) == 1 && magic == SNAPSHOT_MAGIC &&
            fread(&version, sizeof(version), 1, f) == 1 && version == SNAPSHOT_VERSION &&
            fread(&count, sizeof(count), 1, f) == 1) {
            if (count > 0) {
                profiles = calloc(count, sizeof(*profiles));
                if (profiles) {
                    for (i = 0; i < count; i++) {
                        if (fread(&profiles[i], sizeof(*profiles), 1, f) != 1)
                            break;
                    }
                    if (i == count) {
                        *out = profiles;
                        *out_n = count;
                        *src = "snapshot";
                    } else {
                        free(profiles);
                    }
                }
            } else {
                *src = "snapshot";
            }
        }
        fclose(f);
        if (*src)
            return 0;
        /* Corrupt snapshot: fall through to the module allowlist. */
    }
    if (read_allowlist(out, out_n) == 0) {
        *src = "allowlist";
        return 0;
    }
    return -1;
}

int main(int argc, char **argv)
{
    struct app_profile *profiles = NULL;
    size_t n = 0, i;
    const char *src = NULL;
    int fd, applied = 0, failed = 0;

    /* Serialize against the app's periodic snapshot: two concurrent
     * runs in the module's allowlist code are not worth the risk. */
    int lock = open(SNAPSHOT_PATH ".lock", O_CREAT | O_RDWR | O_CLOEXEC, 0600);
    if (lock >= 0)
        (void)flock(lock, LOCK_EX);

    if (argc > 1 && strcmp(argv[1], "--snapshot") == 0)
        return snapshot_run();

    if (load_profiles(&profiles, &n, &src) != 0) {
        printf("GRANT_FAIL=allowlist\n");
        fflush(stdout);
        return 1;
    }
    printf("GRANT_SOURCE=%s\n", src);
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

    /* Manager identity borrowed for the loop; restored after it. */
    (void)become_manager(fd, 1);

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
    (void)setresuid(0, 0, 0);
    close(fd);
    free(profiles);
    printf("GRANT_DONE applied=%d failed=%d\n", applied, failed);
    fflush(stdout);
    return failed == 0 ? 0 : 1;
}
