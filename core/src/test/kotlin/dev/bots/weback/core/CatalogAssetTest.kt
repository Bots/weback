package dev.bots.weback.core

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

class CatalogAssetTest {

    private val assetRoot = File("../assets")

    @Test
    fun catalogAssetDecodesAndMatchesKnownDevice() {
        val text = File(assetRoot, "profiles.json").readText()
        val catalog = ProfileCatalogCodec.decode(text)
        assertEquals(1, catalog.schema)
        assertTrue(catalog.profiles.isNotEmpty())
        assertTrue(catalog.profiles.all { it.methods.isNotEmpty() })
        assertTrue(catalog.profiles.all { p -> p.syms.keys.all { it in p.methods } })
        assertTrue(catalog.profiles.all { p -> p.syms.values.all { File(assetRoot, it).isFile } })

        val matcher = ProfileMatcher(catalog)
        val result = matcher.match(
            "6.12.69-android16-6-p84ec37b-abogkiS948USQS7BZL5-4k",
            "SM-S948U",
            "m3q",
        )
        val match = assertIs<MatchResult.Match>(result)
        assertEquals("S948USQS7BZL5", match.profile.id)
        assertEquals(listOf("99491", "143466"), match.profile.verifiedMethods)
        assertTrue(match.profile.methods.containsAll(listOf("99491", "143466")))
        // 98260 was dropped from the December p84ec37b wave (cred plant freezes
        // those kernels at exec resume); it must not creep back onto this profile.
        assertTrue(!match.profile.methods.contains("98260"))
    }

    @Test
    fun sharedReleaseCatalogNeedsModelTieBreak() {
        val catalog = ProfileCatalogCodec.decode(File(assetRoot, "profiles.json").readText())
        val matcher = ProfileMatcher(catalog)
        val ambiguous = assertIs<MatchResult.Ambiguous>(
            matcher.match("6.1.162-android14-11", null, null)
        )
        assertTrue(ambiguous.candidates.size >= 2)
        val match = assertIs<MatchResult.Match>(
            matcher.match("6.1.162-android14-11", "SM-A556E", "a55")
        )
        assertEquals("SM-A556E", match.profile.id)
        val byModel = assertIs<MatchResult.Match>(
            matcher.match("6.1.162-android14-11", "SM-S926B", "s926")
        )
        assertEquals("S926BXXSJEZK1", byModel.profile.id)
        val byVersion = assertIs<MatchResult.Match>(
            matcher.match(
                "6.1.162-android14-11",
                null,
                null,
                "#1 SMP PREEMPT Mon Dec  7 05:40:56 UTC 2026",
            )
        )
        assertEquals("S926BXXSJEZK1", byVersion.profile.id)
        assertEquals("release + version tie-break", byVersion.reason)
    }
}
