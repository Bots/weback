package dev.bots.weback.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AppGrantsTest {

    @Test
    fun `parses a successful run`() {
        val out = """
            [ksu] manager appid=10357
            GRANT_TOTAL=2
            GRANT_APPLIED=10357
            GRANT_VERIFIED=10357
            GRANT_APPLIED=10451
            GRANT_VERIFIED=10451
            GRANT_DONE applied=2 failed=0
        """.trimIndent()
        val r = AppGrants.parse(out)
        assertEquals(2, r.total)
        assertEquals(2, r.applied)
        assertEquals(0, r.failed)
        assertEquals(2, r.verified)
        assertNull(r.fatal)
        assertTrue(r.ok)
        assertEquals("Applied 2 of 2 grants.", r.summary())
    }

    @Test
    fun `parses partial failure`() {
        val out = """
            [ksu] manager appid=10357
            GRANT_TOTAL=2
            GRANT_APPLIED=10357
            GRANT_FAILED=10451:-1
            GRANT_DONE applied=1 failed=1
        """.trimIndent()
        val r = AppGrants.parse(out)
        assertEquals(2, r.total)
        assertEquals(1, r.applied)
        assertEquals(1, r.failed)
        assertNull(r.fatal)
        assertFalse(r.ok)
        assertEquals("Applied 1 of 2 grants (1 failed).", r.summary())
    }

    @Test
    fun `parses fatal no driver`() {
        val r = AppGrants.parse("GRANT_TOTAL=3\nGRANT_FAIL=no_driver\n")
        assertEquals(3, r.total)
        assertEquals("no_driver", r.fatal)
        assertFalse(r.ok)
        assertEquals("Failed: no_driver.", r.summary())
    }

    @Test
    fun `parses empty allowlist`() {
        val r = AppGrants.parse("GRANT_TOTAL=0\nGRANT_DONE applied=0 failed=0\n")
        assertEquals(0, r.total)
        assertNull(r.fatal)
        assertFalse(r.ok)
        assertEquals("No saved grants found to re-apply.", r.summary())
    }

    @Test
    fun `parses empty output`() {
        val r = AppGrants.parse("")
        assertEquals(0, r.total)
        assertNull(r.fatal)
        assertFalse(r.ok)
    }

    @Test
    fun `parses a successful snapshot`() {
        val out = """
            [ksu] manager appid=10357
            SNAPSHOT_TOTAL=2
            SNAPSHOT_DONE
        """.trimIndent()
        val r = AppGrants.parseSnapshot(out)
        assertEquals(2, r.total)
        assertNull(r.fatal)
        assertTrue(r.ok)
    }

    @Test
    fun `parses snapshot failure`() {
        val r = AppGrants.parseSnapshot("SNAPSHOT_FAIL=no_manager\n")
        assertEquals(0, r.total)
        assertEquals("no_manager", r.fatal)
        assertFalse(r.ok)
    }

    @Test
    fun `parses empty snapshot output`() {
        val r = AppGrants.parseSnapshot("")
        assertEquals(0, r.total)
        assertNull(r.fatal)
        assertFalse(r.ok)
    }
}
