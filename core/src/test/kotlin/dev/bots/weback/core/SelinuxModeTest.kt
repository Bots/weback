package dev.bots.weback.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class SelinuxModeTest {

    @Test
    fun parse_reads_getenforce_output() {
        assertEquals(SelinuxMode.Mode.ENFORCING, SelinuxMode.parse("Enforcing\n"))
        assertEquals(SelinuxMode.Mode.PERMISSIVE, SelinuxMode.parse("Permissive"))
        assertEquals(SelinuxMode.Mode.UNKNOWN, SelinuxMode.parse(""))
    }

    @Test
    fun parse_is_case_insensitive() {
        assertEquals(SelinuxMode.Mode.ENFORCING, SelinuxMode.parse("enforcing"))
        assertEquals(SelinuxMode.Mode.PERMISSIVE, SelinuxMode.parse("PERMISSIVE"))
    }

    @Test
    fun parse_garbage_is_unknown() {
        assertEquals(SelinuxMode.Mode.UNKNOWN, SelinuxMode.parse("su: inaccessible or not found"))
    }

    @Test
    fun set_commands_match_mode() {
        assertEquals("su -c 'setenforce 1'", SelinuxMode.setCommand(SelinuxMode.Mode.ENFORCING))
        assertEquals("su -c 'setenforce 0'", SelinuxMode.setCommand(SelinuxMode.Mode.PERMISSIVE))
    }

    @Test
    fun unknown_mode_cannot_be_set() {
        assertThrows(IllegalArgumentException::class.java) {
            SelinuxMode.setCommand(SelinuxMode.Mode.UNKNOWN)
        }
    }
}
