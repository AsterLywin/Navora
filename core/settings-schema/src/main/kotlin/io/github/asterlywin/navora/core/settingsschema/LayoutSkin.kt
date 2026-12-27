package io.github.asterlywin.navora.core.settingsschema

/**
 * Layout skins: named arrangement presets, the Navora answer to the reference player's
 * skin packages. the reference player ships four built-in skins (Bliss, Charm — the
 * default — Enhance, Panini) and each one redefines every view (player,
 * playlist, library, mini-player, list rows) while its colour themes
 * live inside the skin as a separate choice. Navora keeps that split:
 * ready/file themes paint colours, a layout skin arranges surfaces.
 * This is structure only — no the reference player assets, code or `.acsm` compatibility;
 * every preset is Navora identity (black/silver/red, sharp corners
 * unless the preset itself softens them).
 *
 * [CLASSIC] is the layout Navora already shipped (classic-structure shell):
 * its spec values are the exact dimensions the surfaces used before
 * skins existed, so choosing it changes nothing. Every other preset
 * visibly rearranges the player, library rows/cards, mini-player and
 * bottom surface — there are no dead options.
 */
enum class LayoutSkin { CLASSIC, COMPACT, IMMERSIVE, MINIMAL }

/**
 * Every dimension a layout skin controls, in dp/sp as plain floats so
 * the schema stays pure Kotlin (desktop reads it too). UI code converts
 * with `.dp` / `.sp`; nothing here knows about Compose.
 */
data class LayoutSkinSpec(
    // Player.
    /** Side padding around the cover; 0 = cover bleeds to the edges. */
    val playerCoverHorizontalPaddingDp: Float,
    /**
     * Cover size cap. Without it the flexible middle inverts the
     * presets: compact's smaller transport leaves more height, so its
     * cover would grow bigger than classic's.
     */
    val playerCoverMaxDp: Float,
    val playerCoverCornerDp: Float,
    /** Top-bar / title-block icon buttons (hamburger, favorite, …). */
    val playerTopButtonDp: Float,
    val playerTitleSp: Float,
    val playerSubtitleSp: Float,
    /** Album line under the artist in the title block. */
    val playerShowAlbumLine: Boolean,
    /** Play-count / listened-time line in the title block. */
    val playerShowStatsLine: Boolean,
    val playerWaveformHeightDp: Float,
    val playerTransportRowHeightDp: Float,
    /** Shuffle / prev / next / repeat buttons. */
    val playerTransportButtonDp: Float,
    val playerPlayButtonDp: Float,
    val playerPlayIconDp: Float,
    /** Speed / queue-position / A-B row height. */
    val playerSecondRowHeightDp: Float,
    /** Smart-shuffle chip under the transport surface. */
    val playerShowSmartShuffleChip: Boolean,
    // Library.
    val libraryRowHeightDp: Float,
    val libraryCoverDp: Float,
    /** False = text-only rows (no cover thumbnail). */
    val libraryShowCover: Boolean,
    val libraryTitleSp: Float,
    val librarySubtitleSp: Float,
    /** Card/thumbnail grid spacing and content padding. */
    val libraryGridSpacingDp: Float,
    // Mini-player.
    val miniSeekHeightDp: Float,
    val miniHeightDp: Float,
    val miniCoverDp: Float,
    val miniTitleSp: Float,
    val miniSubtitleSp: Float,
    val miniShowArtistLine: Boolean,
    val miniShowAlbumLine: Boolean,
    /** Prev / next buttons. */
    val miniTransportButtonDp: Float,
    val miniPlayButtonDp: Float,
    // Shell.
    val topBarHeightDp: Float,
    val bottomToolbarHeightDp: Float,
    val bottomToolbarButtonDp: Float,
    /** Drawer width as a fraction of the window (the reference player: 0.8). */
    val drawerWidthFraction: Float,
    /** Corner radius for cards/surfaces the skin shapes. */
    val cornerDp: Float,
)

/** The arrangement each preset paints. CLASSIC = pre-skin dimensions. */
val LayoutSkin.spec: LayoutSkinSpec
    get() = when (this) {
        LayoutSkin.CLASSIC -> LayoutSkinSpec(
            playerCoverHorizontalPaddingDp = 22f,
            playerCoverMaxDp = 520f,
            playerCoverCornerDp = 6f,
            playerTopButtonDp = 47.3f,
            playerTitleSp = 19f,
            playerSubtitleSp = 15f,
            playerShowAlbumLine = true,
            playerShowStatsLine = true,
            playerWaveformHeightDp = 53.3f,
            playerTransportRowHeightDp = 94f,
            playerTransportButtonDp = 58f,
            playerPlayButtonDp = 78f,
            playerPlayIconDp = 36f,
            playerSecondRowHeightDp = 42.7f,
            playerShowSmartShuffleChip = true,
            libraryRowHeightDp = 53.3f,
            libraryCoverDp = 42.7f,
            libraryShowCover = true,
            libraryTitleSp = 15f,
            librarySubtitleSp = 12f,
            libraryGridSpacingDp = 8f,
            miniSeekHeightDp = 13.3f,
            miniHeightDp = 76f,
            miniCoverDp = 56f,
            miniTitleSp = 14.7f,
            miniSubtitleSp = 10.7f,
            miniShowArtistLine = true,
            miniShowAlbumLine = true,
            miniTransportButtonDp = 36f,
            miniPlayButtonDp = 42f,
            topBarHeightDp = 56f,
            bottomToolbarHeightDp = 56f,
            bottomToolbarButtonDp = 48f,
            drawerWidthFraction = 0.8f,
            cornerDp = 8f,
        )
        // Dense everywhere: more tracks on screen, smaller cover and
        // transport, single-line mini-player, narrower drawer.
        LayoutSkin.COMPACT -> LayoutSkinSpec(
            playerCoverHorizontalPaddingDp = 30f,
            playerCoverMaxDp = 300f,
            playerCoverCornerDp = 4f,
            playerTopButtonDp = 42f,
            playerTitleSp = 17f,
            playerSubtitleSp = 13.5f,
            playerShowAlbumLine = true,
            playerShowStatsLine = false,
            playerWaveformHeightDp = 40f,
            playerTransportRowHeightDp = 78f,
            playerTransportButtonDp = 50f,
            playerPlayButtonDp = 62f,
            playerPlayIconDp = 30f,
            playerSecondRowHeightDp = 36f,
            playerShowSmartShuffleChip = false,
            libraryRowHeightDp = 44f,
            libraryCoverDp = 34f,
            libraryShowCover = true,
            libraryTitleSp = 13.5f,
            librarySubtitleSp = 11f,
            libraryGridSpacingDp = 4f,
            miniSeekHeightDp = 8f,
            miniHeightDp = 60f,
            miniCoverDp = 42f,
            miniTitleSp = 13f,
            miniSubtitleSp = 10f,
            miniShowArtistLine = true,
            miniShowAlbumLine = false,
            miniTransportButtonDp = 32f,
            miniPlayButtonDp = 36f,
            topBarHeightDp = 48f,
            bottomToolbarHeightDp = 48f,
            bottomToolbarButtonDp = 42f,
            drawerWidthFraction = 0.72f,
            cornerDp = 4f,
        )
        // Cover-first: edge-to-edge square cover, tall waveform, big
        // transport, roomy rows and mini-player, wider drawer.
        LayoutSkin.IMMERSIVE -> LayoutSkinSpec(
            playerCoverHorizontalPaddingDp = 8f,
            playerCoverMaxDp = 2000f,
            playerCoverCornerDp = 0f,
            playerTopButtonDp = 47.3f,
            playerTitleSp = 21f,
            playerSubtitleSp = 15f,
            playerShowAlbumLine = true,
            playerShowStatsLine = false,
            playerWaveformHeightDp = 64f,
            playerTransportRowHeightDp = 100f,
            playerTransportButtonDp = 60f,
            playerPlayButtonDp = 84f,
            playerPlayIconDp = 40f,
            playerSecondRowHeightDp = 42.7f,
            playerShowSmartShuffleChip = false,
            libraryRowHeightDp = 64f,
            libraryCoverDp = 54f,
            libraryShowCover = true,
            libraryTitleSp = 16f,
            librarySubtitleSp = 12.5f,
            libraryGridSpacingDp = 12f,
            miniSeekHeightDp = 16f,
            miniHeightDp = 84f,
            miniCoverDp = 64f,
            miniTitleSp = 15.5f,
            miniSubtitleSp = 11f,
            miniShowArtistLine = true,
            miniShowAlbumLine = true,
            miniTransportButtonDp = 40f,
            miniPlayButtonDp = 48f,
            topBarHeightDp = 56f,
            bottomToolbarHeightDp = 60f,
            bottomToolbarButtonDp = 50f,
            drawerWidthFraction = 0.85f,
            cornerDp = 0f,
        )
        // Quiet: small centred cover with soft corners, thin waveform,
        // no album/stats lines, text-only library rows, title-only
        // mini-player. Nothing is removed that has no other home —
        // speed/queue/A-B stay, album/artist stay in track info.
        LayoutSkin.MINIMAL -> LayoutSkinSpec(
            playerCoverHorizontalPaddingDp = 40f,
            playerCoverMaxDp = 260f,
            playerCoverCornerDp = 12f,
            playerTopButtonDp = 42f,
            playerTitleSp = 17f,
            playerSubtitleSp = 13f,
            playerShowAlbumLine = false,
            playerShowStatsLine = false,
            playerWaveformHeightDp = 32f,
            playerTransportRowHeightDp = 84f,
            playerTransportButtonDp = 52f,
            playerPlayButtonDp = 68f,
            playerPlayIconDp = 32f,
            playerSecondRowHeightDp = 36f,
            playerShowSmartShuffleChip = false,
            libraryRowHeightDp = 48f,
            libraryCoverDp = 38f,
            libraryShowCover = false,
            libraryTitleSp = 14f,
            librarySubtitleSp = 11.5f,
            libraryGridSpacingDp = 10f,
            miniSeekHeightDp = 6f,
            miniHeightDp = 64f,
            miniCoverDp = 44f,
            miniTitleSp = 14f,
            miniSubtitleSp = 10.5f,
            miniShowArtistLine = false,
            miniShowAlbumLine = false,
            miniTransportButtonDp = 34f,
            miniPlayButtonDp = 38f,
            topBarHeightDp = 52f,
            bottomToolbarHeightDp = 52f,
            bottomToolbarButtonDp = 44f,
            drawerWidthFraction = 0.75f,
            cornerDp = 12f,
        )
    }
