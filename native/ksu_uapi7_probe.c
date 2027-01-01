/*
 * ksu_uapi7_probe: one-shot diagnostic for UAPI7 cmd 24
 * (KSU_IOCTL_GET_UID_POLICY_SNAPSHOT) on the loaded KernelSU-family LKM.
 *
 * Why: the OneSU samsung LKM never writes /data/adb/ksu/.allowlist and its
 * GET_APP_PROFILE (cmd 11) handler ramdumps the kernel when probed for
 * arbitrary uids, so WeBack's grant snapshot stays disabled.  Cmd 24 returns
 * the module's whole uid policy table in one call, which would be a fork-safe
 * enumeration if this fork implements it.
 *
 * Probe shape (run as root, e.g. su -c):
 *   1. driver fd via the reboot-magic kprobe, /dev/ksu fallback
 *   2. GET_MANAGER_APPID (cmd 10, root-safe) for cross-check
 *   3. GET_UID_POLICY_SNAPSHOT (cmd 24, 32-byte cmd, capacity 256)
 *   4. for each returned entry, UID_GRANTED_ROOT (cmd 8) as a sanity check
 *
 * Output is plain lines: PROBE_<name>=... and a final VERDICT= line.
 * Any outcome short of a ramdump is fine; the phone reboots otherwise.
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

#define KSU_IOC(dir, nr, size) \
    (((dir) << 30) | (((size) & 0x3fffu) << 16) | ((('K') & 0xffu) << 8) | ((nr) & 0xffu))
#define KSU_IOC_WRITE 1u
#define KSU_IOC_READ 2u
#define KSU_IOC_RDWR (KSU_IOC_READ | KSU_IOC_WRITE)

struct ksu_get_manager_appid_cmd {
    uint32_t appid;
};
#define KSU_IOCTL_GET_MANAGER_APPID KSU_IOC(KSU_IOC_READ, 10, 0)

struct ksu_uid_granted_root_cmd {
    uint32_t uid;
    uint8_t granted;
};
#define KSU_IOCTL_UID_GRANTED_ROOT KSU_IOC(KSU_IOC_RDWR, 8, 0)

/* Upstream uapi/supercall.h: UAPI7 cmd 24. */
struct ksu_uid_policy {
    uint32_t uid;
    uint8_t allow_su;
    uint8_t umount_modules;
    uint16_t reserved;
};

struct ksu_get_uid_policy_snapshot_cmd {
    uint64_t entries;            /* in: pointer to ksu_uid_policy array */
    uint64_t generation;         /* out */
    uint32_t capacity;           /* in: array capacity in entries */
    uint32_t count;              /* out: required entry count */
    uint32_t manager_appid;      /* out: 0xffffffff if no manager */
    uint8_t default_umount_modules; /* out */
    uint8_t reserved[3];         /* in: must be 0 */
};
#define KSU_IOCTL_GET_UID_POLICY_SNAPSHOT \
    KSU_IOC(KSU_IOC_RDWR, 24, sizeof(struct ksu_get_uid_policy_snapshot_cmd))

/* Deprecated cmd 6 layout: the handler writes uids[0..127] at offset 0
 * and the u32 count at offset 512.  The Dec 28 session saw the size-0
 * ioctl encoding ramdump this fork; the fixed-struct encoding (ioctl
 * size field = 520) is the untested candidate. */
struct ksu_get_allow_list_cmd {
    uint32_t uids[128];
    uint32_t count;
    uint8_t allow;
};
#define KSU_IOCTL_GET_ALLOW_LIST_FIXED KSU_IOC(KSU_IOC_RDWR, 6, 520)

#define KSU_INSTALL_MAGIC1 0xdeadbeefu
#define KSU_INSTALL_MAGIC2 0xcafebabeu
#define PROBE_CAPACITY 256

static int ksu_driver_fd(void)
{
    int fd = -1;

    errno = 0;
    syscall(SYS_reboot, KSU_INSTALL_MAGIC1, KSU_INSTALL_MAGIC2, 0, &fd);
    if (fd >= 0)
        return fd;
    return open("/dev/ksu", O_RDWR | O_CLOEXEC);
}

int main(void)
{
    struct ksu_get_uid_policy_snapshot_cmd snap;
    static struct ksu_uid_policy policies[PROBE_CAPACITY];
    struct ksu_get_manager_appid_cmd mgr = { 0, };
    int fd, rc, i, granted_ok = 0, granted_bad = 0;

    fd = ksu_driver_fd();
    if (fd < 0) {
        printf("PROBE_FD=fail errno=%d\n", errno);
        printf("VERDICT=no-driver-fd\n");
        return 1;
    }
    printf("PROBE_FD=ok\n");

    if (ioctl(fd, KSU_IOCTL_GET_MANAGER_APPID, &mgr) != 0)
        printf("PROBE_MANAGER_APPID=err errno=%d\n", errno);
    else
        printf("PROBE_MANAGER_APPID=%u\n", mgr.appid);

    memset(&snap, 0, sizeof(snap));
    memset(policies, 0, sizeof(policies));
    snap.entries = (uint64_t)(uintptr_t)policies;
    snap.capacity = PROBE_CAPACITY;

    errno = 0;
    rc = ioctl(fd, KSU_IOCTL_GET_UID_POLICY_SNAPSHOT, &snap);
    if (rc != 0) {
        struct ksu_get_allow_list_cmd fixed;
        int rc6;

        printf("PROBE_SNAPSHOT=err rc=%d errno=%d (%s)\n", rc, errno,
               strerror(errno));
        /* Fallback: deprecated cmd 6 with the fixed-struct encoding. */
        memset(&fixed, 0, sizeof(fixed));
        errno = 0;
        rc6 = ioctl(fd, KSU_IOCTL_GET_ALLOW_LIST_FIXED, &fixed);
        if (rc6 != 0) {
            printf("PROBE_ALLOWLIST_FIXED=err rc=%d errno=%d (%s)\n", rc6,
                   errno, strerror(errno));
            printf("VERDICT=cmd24-unsupported cmd6-unsupported\n");
            close(fd);
            return 1;
        }
        printf("PROBE_ALLOWLIST_FIXED=ok count=%u allow=%u\n", fixed.count,
               fixed.allow);
        for (i = 0; i < (int)fixed.count && i < 128; i++) {
            struct ksu_uid_granted_root_cmd g;
            memset(&g, 0, sizeof(g));
            g.uid = fixed.uids[i];
            printf("ENTRY=%u\n", fixed.uids[i]);
            if (ioctl(fd, KSU_IOCTL_UID_GRANTED_ROOT, &g) == 0)
                printf("  GRANTED_ROOT=%u\n", g.granted);
        }
        printf("VERDICT=cmd24-unsupported cmd6-fixed-works count=%u\n",
               fixed.count);
        close(fd);
        return 0;
    }

    printf("PROBE_SNAPSHOT=ok count=%u capacity_used=%u generation=%llu "
           "manager_appid=%u default_umount=%u\n",
           snap.count, snap.capacity, (unsigned long long)snap.generation,
           snap.manager_appid, snap.default_umount_modules);

    if (snap.count > PROBE_CAPACITY) {
        printf("PROBE_TRUNCATED=need=%u have=%u\n", snap.count, PROBE_CAPACITY);
        snap.count = PROBE_CAPACITY;
    }

    for (i = 0; i < (int)snap.count; i++) {
        struct ksu_uid_granted_root_cmd g;
        memset(&g, 0, sizeof(g));
        g.uid = policies[i].uid;
        printf("ENTRY=%u allow_su=%u umount=%u\n", policies[i].uid,
               policies[i].allow_su, policies[i].umount_modules);
        if (ioctl(fd, KSU_IOCTL_UID_GRANTED_ROOT, &g) == 0) {
            printf("  GRANTED_ROOT=%u\n", g.granted);
            if (g.granted == policies[i].allow_su || policies[i].allow_su)
                granted_ok++;
            else
                granted_bad++;
        }
    }
    printf("PROBE_CROSSCHECK ok=%d bad=%d\n", granted_ok, granted_bad);
    printf("VERDICT=cmd24-supported entries=%u\n", snap.count);
    close(fd);
    return 0;
}
