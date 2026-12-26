package dev.bots.weback.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class FirmwareUpdatesTest {
    @Test
    fun `parses pm list output`() {
        val out = "package:com.wssyncml.dm\npackage:com.sec.android.soagent\n\n  package:com.idm.fotaagent  \n"
        assertEquals(
            setOf("com.wssyncml.dm", "com.sec.android.soagent", "com.idm.fotaagent"),
            FirmwareUpdates.packageLines(out),
        )
    }

    @Test
    fun `empty output parses to empty set`() {
        assertEquals(emptySet(), FirmwareUpdates.packageLines(""))
    }

    @Test
    fun `state is unavailable when nothing installed`() {
        assertEquals(
            FirmwareUpdates.State.UNAVAILABLE,
            FirmwareUpdates.state(emptySet(), emptySet()),
        )
    }

    @Test
    fun `state is disabled when all installed packages are disabled`() {
        assertEquals(
            FirmwareUpdates.State.DISABLED,
            FirmwareUpdates.state(setOf("a", "b"), setOf("a", "b", "c")),
        )
    }

    @Test
    fun `state is partial when only some are disabled`() {
        assertEquals(
            FirmwareUpdates.State.PARTIAL,
            FirmwareUpdates.state(setOf("a", "b"), setOf("a")),
        )
    }

    @Test
    fun `state is enabled when none disabled`() {
        assertEquals(
            FirmwareUpdates.State.ENABLED,
            FirmwareUpdates.state(setOf("a"), setOf()),
        )
    }

    @Test
    fun `commands target only installed packages`() {
        val cmds = FirmwareUpdates.disableCommands(setOf("com.wssyncml.dm"))
        assertEquals(listOf("pm disable-user --user 0 com.wssyncml.dm"), cmds)
        assertEquals(
            listOf("pm enable com.wssyncml.dm"),
            FirmwareUpdates.enableCommands(setOf("com.wssyncml.dm")),
        )
    }

    @Test
    fun `installed ota packages filters to known list`() {
        val out = "package:com.reddit.frontpage\npackage:com.sec.android.soagent\n" +
            "package:dev.bots.weback\npackage:com.wssyncml.dm\n"
        assertEquals(
            setOf("com.sec.android.soagent", "com.wssyncml.dm"),
            FirmwareUpdates.installedOtaPackages(out),
        )
    }

    @Test
    fun `known samsung ota packages are listed`() {
        assertTrue(FirmwareUpdates.PACKAGES.contains("com.wssyncml.dm"))
        assertTrue(FirmwareUpdates.PACKAGES.contains("com.sec.android.soagent"))
    }
}
