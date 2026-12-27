package io.github.asterlywin.navora.core.settingsschema

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LayoutSkinTest {

    @Test
    fun `classic spec matches the approved mock proportions`() {
        val spec = LayoutSkin.CLASSIC.spec
        // Player (classic-structure shell as shipped).
        assertEquals(22f, spec.playerCoverHorizontalPaddingDp, 0f)
        assertEquals(47.3f, spec.playerTopButtonDp, 0f)
        assertEquals(53.3f, spec.playerWaveformHeightDp, 0f)
        assertEquals(94f, spec.playerTransportRowHeightDp, 0f)
        assertEquals(78f, spec.playerPlayButtonDp, 0f)
        assertEquals(42.7f, spec.playerSecondRowHeightDp, 0f)
        assertTrue(spec.playerShowAlbumLine)
        assertTrue(spec.playerShowStatsLine)
        assertTrue(spec.playerShowSmartShuffleChip)
        // Library rows (the reference player common.playlist.card density).
        assertEquals(53.3f, spec.libraryRowHeightDp, 0f)
        assertEquals(42.7f, spec.libraryCoverDp, 0f)
        assertTrue(spec.libraryShowCover)
        // Mini-player + shell.
        assertEquals(13.3f, spec.miniSeekHeightDp, 0f)
        assertEquals(76f, spec.miniHeightDp, 0f)
        assertEquals(56f, spec.miniCoverDp, 0f)
        assertEquals(56f, spec.topBarHeightDp, 0f)
        assertEquals(56f, spec.bottomToolbarHeightDp, 0f)
        assertEquals(0.8f, spec.drawerWidthFraction, 0f)
        assertEquals(LayoutSkin.CLASSIC, NavoraSettings().layoutSkin)
    }

    @Test
    fun `every preset visibly rearranges every surface`() {
        val specs = LayoutSkin.entries.map { it.spec }
        // No two presets share a spec, and each surface dimension that
        // defines the preset family takes more than one value.
        assertEquals(specs.size, specs.toSet().size)
        fun distinct(values: List<Any>) = values.toSet().size
        assertTrue(distinct(specs.map { it.playerCoverHorizontalPaddingDp }) > 1)
        assertTrue(distinct(specs.map { it.playerWaveformHeightDp }) == specs.size)
        assertTrue(distinct(specs.map { it.libraryRowHeightDp }) == specs.size)
        assertTrue(distinct(specs.map { it.miniHeightDp }) == specs.size)
        assertTrue(distinct(specs.map { it.bottomToolbarHeightDp }) > 1)
        assertTrue(distinct(specs.map { it.drawerWidthFraction }) == specs.size)
        // Direction sanity: compact is denser than classic, immersive
        // is roomier, minimal hides lines classic shows.
        assertTrue(
            LayoutSkin.COMPACT.spec.libraryRowHeightDp <
                LayoutSkin.CLASSIC.spec.libraryRowHeightDp,
        )
        assertTrue(
            LayoutSkin.IMMERSIVE.spec.playerCoverHorizontalPaddingDp <
                LayoutSkin.CLASSIC.spec.playerCoverHorizontalPaddingDp,
        )
        assertTrue(!LayoutSkin.MINIMAL.spec.libraryShowCover)
        assertTrue(!LayoutSkin.MINIMAL.spec.miniShowArtistLine)
    }

    @Test
    fun `layout skin round trips through settings map and backup`() {
        for (skin in LayoutSkin.entries) {
            val settings = NavoraSettings(layoutSkin = skin)
            assertEquals(skin, NavoraSettings.fromMap(settings.toMap()).layoutSkin)
            val encoded = BackupCodec.encodeSettings(settings)
            assertTrue(encoded.contains("layout_skin"))
            val decoded = BackupCodec.decodeSettings(encoded)
            assertTrue(decoded is BackupResult.Ok)
            assertEquals(
                skin,
                (decoded as BackupResult.Ok).value.layoutSkin,
            )
        }
        // Old maps without the key, and unknown values, stay classic.
        assertEquals(
            LayoutSkin.CLASSIC,
            NavoraSettings.fromMap(emptyMap()).layoutSkin,
        )
        assertEquals(
            LayoutSkin.CLASSIC,
            NavoraSettings.fromMap(
                mapOf(NavoraSettings.KEY_LAYOUT_SKIN to "acsm-import"),
            ).layoutSkin,
        )
    }
}
