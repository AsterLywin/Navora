package io.github.asterlywin.navora.desktop

import io.github.asterlywin.navora.core.domain.LibraryGrouping
import io.github.asterlywin.navora.core.dspmath.EqualizerPreset
import io.github.asterlywin.navora.core.dspmath.EqualizerSettings
import io.github.asterlywin.navora.core.dspmath.ReplayGainMode
import io.github.asterlywin.navora.core.lyrics.LyricsDocument
import io.github.asterlywin.navora.core.model.Track
import io.github.asterlywin.navora.core.settingsschema.AppLanguage
import io.github.asterlywin.navora.core.settingsschema.FileTheme
import io.github.asterlywin.navora.core.settingsschema.NavoraSettings
import io.github.asterlywin.navora.core.settingsschema.ThemeFileResult
import io.github.asterlywin.navora.core.settingsschema.ThemeMode
import io.github.asterlywin.navora.core.settingsschema.BackupResult
import io.github.asterlywin.navora.player.api.RepeatMode
import java.awt.BorderLayout
import java.awt.Color
import java.awt.ComponentOrientation
import java.awt.Dimension
import java.awt.FlowLayout
import java.awt.Font
import java.awt.Graphics
import java.awt.Graphics2D
import java.awt.RenderingHints
import java.awt.Desktop
import java.awt.GridLayout
import java.awt.MenuItem
import java.awt.PopupMenu
import java.awt.SystemTray
import java.awt.TrayIcon
import java.awt.datatransfer.DataFlavor
import java.awt.dnd.DnDConstants
import java.awt.dnd.DropTarget
import java.awt.dnd.DropTargetAdapter
import java.awt.dnd.DropTargetDropEvent
import java.awt.event.KeyAdapter
import java.awt.event.KeyEvent
import java.awt.event.MouseAdapter
import java.awt.event.MouseEvent
import java.awt.geom.Path2D
import java.io.File
import javax.swing.BorderFactory
import javax.swing.JCheckBox
import javax.swing.JCheckBoxMenuItem
import javax.swing.JDialog
import javax.swing.JPasswordField
import javax.swing.JPopupMenu
import javax.swing.JTextArea
import javax.swing.DefaultListModel
import javax.swing.JButton
import javax.swing.JComboBox
import javax.swing.JFileChooser
import javax.swing.JFrame
import javax.swing.JLabel
import javax.swing.JList
import javax.swing.JMenu
import javax.swing.JMenuBar
import javax.swing.JMenuItem
import javax.swing.JOptionPane
import javax.swing.JPanel
import javax.swing.JScrollPane
import javax.swing.JSlider
import javax.swing.JSplitPane
import javax.swing.JTable
import javax.swing.JTextField
import javax.swing.JToggleButton
import javax.swing.ListSelectionModel
import javax.swing.SwingUtilities
import javax.swing.Timer
import javax.swing.filechooser.FileNameExtensionFilter
import javax.swing.table.DefaultTableModel
import kotlin.concurrent.thread

/**
 * Navora desktop (Windows-first, runs anywhere a JVM does).
 *
 * UI tech choice, phase 8: Swing/AWT from inside the JDK. Compose Desktop
 * would ship Skiko native libraries and a GPU-oriented renderer — weight a
 * Core 2 Duo / 8 GB / no-GPU machine does not need. Swing adds zero native
 * code, zero extra download beyond the JRE, and the whole app stays a few
 * MB of JARs. The shared pure-Kotlin core does the real work either way.
 */
fun main(args: Array<String>) {
    if (args.contains("--self-test")) {
        // Headless smoke path used by packaging/CI: core loads, strings load.
        val fa = DesktopStrings(persian = true)
        val en = DesktopStrings(persian = false)
        check(DesktopStrings.keys(true) == DesktopStrings.keys(false)) { "string parity" }
        println("Navora desktop self-test OK: ${fa.get("app_name")} / ${en.get("app_name")}")
        return
    }
    SwingUtilities.invokeLater { NavoraDesktopApp().show() }
}

/** Shadow-mask identity palette (docs/IDENTITY-fa.md), file-theme aware. */
data class Palette(
    val background: Color,
    val card: Color,
    val border: Color,
    val text: Color,
    val textSecondary: Color,
    val accent: Color,
    val live: Color,
) {
    companion object {
        val DARK = Palette(
            Color(0x05, 0x06, 0x07), Color(0x10, 0x12, 0x14), Color(0x2A, 0x2E, 0x33),
            Color(0xF2, 0xF3, 0xF5), Color(0x9A, 0xA3, 0xAD), Color(0xC7, 0xCD, 0xD6),
            Color(0xE1, 0x1D, 0x2E),
        )
        val LIGHT = Palette(
            Color(0xF2, 0xF3, 0xF5), Color(0xFF, 0xFF, 0xFF), Color(0xC7, 0xCD, 0xD6),
            Color(0x05, 0x06, 0x07), Color(0x5A, 0x63, 0x6D), Color(0x2A, 0x2E, 0x33),
            Color(0xE1, 0x1D, 0x2E),
        )

        fun of(settings: NavoraSettings, fileTheme: FileTheme?): Palette {
            if (fileTheme != null) {
                fun c(argb: Long) = Color(argb.toInt(), true)
                return Palette(
                    c(fileTheme.background), c(fileTheme.card), c(fileTheme.border),
                    c(fileTheme.text), c(fileTheme.textSecondary), c(fileTheme.accent),
                    c(fileTheme.live),
                )
            }
            return if (settings.themeMode == ThemeMode.LIGHT) LIGHT else DARK
        }
    }
}

/** The balanced headphone launcher icon, drawn from its vector path. */
class IconPanel(private val palette: Palette) : JPanel() {
    init {
        preferredSize = Dimension(44, 44)
        background = palette.background
        isOpaque = true
    }

    override fun paintComponent(g: Graphics) {
        super.paintComponent(g)
        val g2 = g as Graphics2D
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
        val scale = minOf(width, height) / 100.0
        g2.translate((width - 100 * scale) / 2, (height - 100 * scale) / 2)
        g2.scale(scale, scale)
        g2.color = palette.text
        g2.fill(path(WHITE_PATH))
        g2.color = palette.live
        g2.fill(path(RED_PATH))
    }

    private fun path(data: String): Path2D {
        val result = Path2D.Double(Path2D.WIND_EVEN_ODD)
        val tokens = Regex("[MLZ]|-?\\d+\\.?\\d*").findAll(data).map { it.value }.toList()
        var i = 0
        while (i < tokens.size) {
            when (tokens[i]) {
                "M" -> { result.moveTo(tokens[i + 1].toDouble(), tokens[i + 2].toDouble()); i += 3 }
                "L" -> { result.lineTo(tokens[i + 1].toDouble(), tokens[i + 2].toDouble()); i += 3 }
                "Z" -> { result.closePath(); i += 1 }
                else -> i += 1
            }
        }
        return result
    }

    companion object {
        // Vectorized by Muse from Aster's generated icon (navora_identity/icon_path.txt).
        private const val WHITE_PATH =
            "M38.92,6 L60.92,5.94 L80.46,17.07 L92.13,35.63 L93.95,55.31 L91.54,65.77 " +
                "L85.49,54.3 L83.99,38.43 L74.68,23.56 L59.1,14.67 L40.79,14.67 L25.38,23.39 " +
                "L15.9,38.43 L14.4,54.3 L8.3,65.71 L5.95,55.31 L7.98,35.18 L19.6,16.9 Z " +
                "M24.68,53.07 L25.22,53.3 L37.1,90.76 L29.02,93.94 L14.83,87.4 L9.48,70.18 " +
                "L16.87,55.87 Z M74.78,53.07 L83.03,55.87 L90.41,70.18 L85.06,87.4 " +
                "L70.88,93.94 L62.79,90.76 Z"
        private const val RED_PATH = "M49.73,60.01 L50.11,59.95 L59.15,69.51 L50,79.3 L40.74,69.62 Z"
    }
}

class NavoraDesktopApp(
    private val store: DesktopStore = DesktopStore(),
) {
    private var settings: NavoraSettings = store.loadSettings()
    private var strings = DesktopStrings(persian = settings.language != AppLanguage.ENGLISH)
    private var palette = Palette.of(settings, settings.activeFileThemeId?.let { store.loadTheme(it) })
    private var state = store.loadState()
    private var library: List<Track> = emptyList()
    private var playlists: List<DesktopPlaylist> = emptyList()
    private var shownTracks: List<Track> = emptyList()
    private var trackData: MutableMap<String, DesktopStore.TrackData> =
        store.loadTrackData().toMutableMap()
    private var stations: List<RadioStation> = store.loadStations()
    /** WebDAV Basic-auth headers by origin, session only (never persisted). */
    private val webDavHeaders = HashMap<String, String>()
    private var sortColumn: LibraryColumn = LibraryColumn.TITLE
    private var sortAscending: Boolean = true
    private var trayIcon: TrayIcon? = null
    private var lyricsDocument: LyricsDocument? = null
    private var lyricsArea: JTextArea? = null
    private var lyricsTrackUri: String? = null

    private val player = DesktopPlayer(strings = strings)

    private lateinit var frame: JFrame
    private lateinit var tableModel: DefaultTableModel
    private lateinit var table: JTable
    private lateinit var playlistModel: DefaultListModel<String>
    private lateinit var queueModel: DefaultListModel<String>
    private lateinit var nowLabel: JLabel
    private lateinit var statusLabel: JLabel
    private lateinit var positionSlider: JSlider
    private lateinit var playButton: JButton
    private var sliderFromUser = false

    fun show() {
        buildFrame()
        frame.isVisible = true
        player.setVolume(state.volumePercent)
        player.applyDsp(settings.dsp)
        player.streamHeaders = { url ->
            webDavHeaders.entries.firstOrNull { url.startsWith(it.key) }
                ?.let { mapOf("Authorization" to it.value) } ?: emptyMap()
        }
        installTray()
        if (state.roots.isNotEmpty()) rescan(restoreQueue = true)
    }

    private fun buildFrame() {
        frame = JFrame(strings.get("app_name"))
        frame.defaultCloseOperation = JFrame.DO_NOTHING_ON_CLOSE
        frame.minimumSize = Dimension(880, 560)
        frame.setSize(1100, 700)
        frame.componentOrientation =
            if (strings.rtl) ComponentOrientation.RIGHT_TO_LEFT else ComponentOrientation.LEFT_TO_RIGHT
        val root = JPanel(BorderLayout())
        root.background = palette.background
        frame.contentPane = root
        frame.jMenuBar = menuBar()

        // Header: icon + now playing + search
        val header = JPanel(BorderLayout())
        header.background = palette.background
        header.add(IconPanel(palette), BorderLayout.LINE_START)
        nowLabel = label(strings.get("nothing_playing"), bold = true)
        header.add(nowLabel, BorderLayout.CENTER)
        val search = JTextField(22)
        search.toolTipText = strings.get("search_hint")
        search.addActionListener { applySearch(search.text) }
        header.add(search, BorderLayout.LINE_END)
        root.add(header, BorderLayout.NORTH)

        // Library table
        tableModel = object : DefaultTableModel(
            arrayOf(
                strings.get("col_favorite"), strings.get("col_title"),
                strings.get("col_artist"), strings.get("col_album"),
                strings.get("col_duration"), strings.get("col_rating"),
                strings.get("col_format"),
            ), 0,
        ) {
            override fun isCellEditable(row: Int, column: Int) = false
        }
        table = JTable(tableModel)
        table.setSelectionMode(ListSelectionModel.MULTIPLE_INTERVAL_SELECTION)
        table.tableHeader.toolTipText = strings.get("sort_hint")
        table.tableHeader.addMouseListener(object : MouseAdapter() {
            override fun mouseClicked(e: MouseEvent) {
                val column = LibraryColumn.entries.getOrNull(
                    table.columnModel.getColumnIndexAtX(e.x),
                ) ?: return
                if (column == sortColumn) {
                    sortAscending = !sortAscending
                } else {
                    sortColumn = column
                    sortAscending = true
                }
                showTracks(LibrarySort.sort(shownTracks, sortColumn, sortAscending))
            }
        })
        table.background = palette.card
        table.foreground = palette.text
        table.gridColor = palette.border
        table.rowHeight = 24
        table.addMouseListener(object : MouseAdapter() {
            override fun mouseClicked(e: MouseEvent) {
                if (e.clickCount == 2 && !e.isPopupTrigger) {
                    val row = table.selectedRow
                    if (row in shownTracks.indices) player.playQueue(shownTracks, row)
                }
            }

            override fun mousePressed(e: MouseEvent) = maybePopup(e)
            override fun mouseReleased(e: MouseEvent) = maybePopup(e)

            private fun maybePopup(e: MouseEvent) {
                if (!e.isPopupTrigger) return
                val row = table.rowAtPoint(e.point)
                if (row >= 0 && row !in table.selectedRows) {
                    table.setRowSelectionInterval(row, row)
                }
                if (selectedTracks().isNotEmpty()) {
                    trackContextMenu().show(table, e.x, e.y)
                }
            }
        })
        installDropTarget(table)
        val tableScroll = JScrollPane(table)
        tableScroll.viewport.background = palette.card
        tableScroll.border = BorderFactory.createLineBorder(palette.border)

        // Playlists + queue side panel
        playlistModel = DefaultListModel()
        val playlistList = JList(playlistModel)
        styleList(playlistList)
        playlistList.addMouseListener(object : MouseAdapter() {
            override fun mouseClicked(e: MouseEvent) {
                if (e.clickCount == 2) {
                    val index = playlistList.selectedIndex
                    playlists.getOrNull(index)?.let { showTracks(it.tracks) }
                }
            }
        })
        queueModel = DefaultListModel()
        val queueList = JList(queueModel)
        styleList(queueList)
        queueList.addMouseListener(object : MouseAdapter() {
            override fun mouseClicked(e: MouseEvent) {
                if (e.clickCount == 2 && queueList.selectedIndex >= 0) {
                    player.seekToIndex(queueList.selectedIndex)
                }
            }
        })
        val side = JSplitPane(
            JSplitPane.VERTICAL_SPLIT,
            titled(strings.get("playlists"), JScrollPane(playlistList)),
            titled(strings.get("queue"), JScrollPane(queueList)),
        )
        side.dividerLocation = 220
        side.background = palette.background

        val split = JSplitPane(JSplitPane.HORIZONTAL_SPLIT, side, tableScroll)
        split.dividerLocation = 240
        split.background = palette.background
        root.add(split, BorderLayout.CENTER)

        // Transport
        val transport = JPanel(BorderLayout())
        transport.background = palette.background
        positionSlider = JSlider(0, 1000, 0)
        positionSlider.background = palette.background
        positionSlider.addChangeListener {
            if (positionSlider.valueIsAdjusting) sliderFromUser = true
            else if (sliderFromUser) {
                sliderFromUser = false
                val duration = player.state.value.durationMs
                if (duration > 0) player.seekTo(duration * positionSlider.value / 1000)
            }
        }
        transport.add(positionSlider, BorderLayout.NORTH)
        val buttons = JPanel(FlowLayout(FlowLayout.CENTER, 6, 4))
        buttons.background = palette.background
        buttons.add(button("⏮", strings.get("previous")) { player.previous() })
        playButton = button("▶", strings.get("play")) { player.togglePlayPause() }
        buttons.add(playButton)
        buttons.add(button("⏭", strings.get("next")) { player.next() })
        buttons.add(button("⏹", strings.get("stop")) { player.stop() })
        val shuffle = JToggleButton(strings.get("shuffle"))
        styleButton(shuffle)
        shuffle.addActionListener { player.setShuffle(shuffle.isSelected) }
        buttons.add(shuffle)
        val repeat = button(strings.get("repeat")) { player.cycleRepeat() }
        buttons.add(repeat)
        buttons.add(label(strings.get("volume")))
        val volume = JSlider(0, 100, state.volumePercent)
        volume.preferredSize = Dimension(110, 24)
        volume.background = palette.background
        volume.addChangeListener {
            player.setVolume(volume.value)
            state = state.copy(volumePercent = volume.value)
            // persistState rewrites the whole queue file; per drag tick
            // that is disk IO on the EDT. Save once on release.
            if (!volume.valueIsAdjusting) persistState()
        }
        buttons.add(volume)
        transport.add(buttons, BorderLayout.CENTER)
        statusLabel = label(strings.get("status_ready"))
        transport.add(statusLabel, BorderLayout.SOUTH)
        root.add(transport, BorderLayout.SOUTH)

        Timer(400) { refreshTransport(); refreshLyricsHighlight() }.start()
        installDropTarget(root)
        installHotkeys(root)
        frame.addWindowListener(object : java.awt.event.WindowAdapter() {
            override fun windowClosing(e: java.awt.event.WindowEvent) {
                persistState()
                store.saveSettings(settings)
                if (state.closeToTray && trayIcon != null) {
                    frame.isVisible = false
                } else {
                    exitApp()
                }
            }
        })
    }

    private fun menuBar(): JMenuBar {
        val bar = JMenuBar()
        bar.background = palette.card
        val libraryMenu = JMenu(strings.get("library"))
        libraryMenu.add(item(strings.get("add_folder")) { addFolder() })
        libraryMenu.add(item(strings.get("rescan")) { rescan() })
        libraryMenu.add(item(strings.get("import_playlist")) { importPlaylist() })
        libraryMenu.add(item(strings.get("export_playlist")) { exportPlaylist() })
        libraryMenu.add(item(strings.get("radio_add")) { addStation() })
        for (station in stations) {
            libraryMenu.add(item(strings.get("radio") + ": " + station.name) {
                player.playQueue(listOf(station.toTrack()), 0)
            })
        }
        libraryMenu.add(item(strings.get("webdav")) { webDavDialog() })
        bar.add(libraryMenu)
        val dspMenu = JMenu(strings.get("dsp"))
        dspMenu.add(item(strings.get("dsp")) { dspDialog() })
        dspMenu.add(item(strings.get("lyrics")) {
            player.state.value.currentTrack?.let { showLyrics(it) }
        })
        bar.add(dspMenu)
        val settingsMenu = JMenu(strings.get("settings"))
        settingsMenu.add(item(strings.get("language") + ": " + strings.get("language_fa")) {
            setLanguage(AppLanguage.PERSIAN)
        })
        settingsMenu.add(item(strings.get("language") + ": " + strings.get("language_en")) {
            setLanguage(AppLanguage.ENGLISH)
        })
        settingsMenu.add(item(strings.get("theme_dark")) {
            settings = settings.copy(themeMode = ThemeMode.DARK, activeFileThemeId = null)
            rebuild()
        })
        settingsMenu.add(item(strings.get("theme_light")) {
            settings = settings.copy(themeMode = ThemeMode.LIGHT, activeFileThemeId = null)
            rebuild()
        })
        settingsMenu.add(item(strings.get("import_theme")) { importTheme() })
        settingsMenu.add(item(strings.get("import_settings")) { importSettings() })
        settingsMenu.add(item(strings.get("export_settings")) { exportSettings() })
        settingsMenu.add(item(strings.get("import_backup")) { importBackup() })
        settingsMenu.add(item(strings.get("export_backup")) { exportBackup() })
        val closeToTrayItem = JCheckBoxMenuItem(
            strings.get("close_to_tray"), state.closeToTray,
        )
        closeToTrayItem.addActionListener {
            state = state.copy(closeToTray = closeToTrayItem.isSelected)
            persistState()
            if (state.closeToTray) installTray()
        }
        settingsMenu.add(closeToTrayItem)
        bar.add(settingsMenu)
        val aboutMenu = JMenu(strings.get("about"))
        aboutMenu.add(item(strings.get("about")) {
            JOptionPane.showMessageDialog(
                frame, strings.get("about_text"),
                strings.get("about"), JOptionPane.INFORMATION_MESSAGE,
            )
        })
        bar.add(aboutMenu)
        return bar
    }

    private fun item(text: String, action: () -> Unit): JMenuItem =
        JMenuItem(text).apply { addActionListener { action() } }

    private fun label(text: String, bold: Boolean = false): JLabel =
        JLabel(text).apply {
            foreground = palette.text
            font = Font(Font.SANS_SERIF, if (bold) Font.BOLD else Font.PLAIN, 13)
        }

    private fun button(text: String, tooltip: String = text, action: () -> Unit): JButton =
        JButton(text).apply {
            toolTipText = tooltip
            styleButton(this)
            addActionListener { action() }
        }

    private fun styleButton(button: javax.swing.AbstractButton) {
        button.background = palette.card
        button.foreground = palette.text
        button.border = BorderFactory.createLineBorder(palette.border)
        button.isFocusPainted = false
    }

    private fun styleList(list: JList<String>) {
        list.background = palette.card
        list.foreground = palette.text
        list.selectionBackground = palette.border
        list.selectionForeground = palette.text
    }

    private fun titled(title: String, component: java.awt.Component): JPanel {
        val panel = JPanel(BorderLayout())
        panel.background = palette.background
        panel.add(label(title, bold = true), BorderLayout.NORTH)
        panel.add(component, BorderLayout.CENTER)
        return panel
    }

    private fun rebuild() {
        store.saveSettings(settings)
        strings = DesktopStrings(persian = settings.language != AppLanguage.ENGLISH)
        palette = Palette.of(settings, settings.activeFileThemeId?.let { store.loadTheme(it) })
        val location = frame.location
        val size = frame.size
        frame.dispose()
        buildFrame()
        frame.location = location
        frame.size = size
        frame.isVisible = true
        showTracks(shownTracks.ifEmpty { library })
        refreshPlaylists()
    }

    private fun setLanguage(language: AppLanguage) {
        settings = settings.copy(language = language)
        rebuild()
    }

    private fun addFolder() {
        val chooser = JFileChooser()
        chooser.fileSelectionMode = JFileChooser.DIRECTORIES_ONLY
        if (chooser.showOpenDialog(frame) == JFileChooser.APPROVE_OPTION) {
            val path = chooser.selectedFile.canonicalPath
            if (path !in state.roots) state = state.copy(roots = state.roots + path)
            persistState()
            rescan()
        }
    }

    private fun rescan(restoreQueue: Boolean = false) {
        statusLabel.text = strings.get("status_scanning")
        thread(name = "navora-scan", isDaemon = true) {
            val result = LibraryScanner.scan(state.roots.map { File(it) })
            SwingUtilities.invokeLater {
                library = store.applyTrackData(result.tracks)
                playlists = store.loadPlaylists(library)
                showTracks(library)
                refreshPlaylists()
                statusLabel.text = strings.format("status_tracks", library.size)
                if (restoreQueue && state.queuePaths.isNotEmpty()) {
                    val byPath = library.associateBy { it.uri }
                    val queue = state.queuePaths.mapNotNull { byPath[it] }
                    if (queue.isNotEmpty()) {
                        player.playQueue(
                            queue,
                            state.queueIndex.coerceIn(0, queue.lastIndex),
                            state.queuePositionMs,
                        )
                        player.pause()
                    }
                }
            }
        }
    }

    private fun showTracks(tracks: List<Track>) {
        shownTracks = tracks
        tableModel.rowCount = 0
        for (track in tracks) {
            tableModel.addRow(
                arrayOf<Any>(
                    if (track.isFavorite) "★" else "",
                    track.title, track.artistDisplay, track.album,
                    formatDuration(track.durationMs),
                    if (track.rating > 0) "★".repeat(track.rating) else "",
                    Formats.extensionOfName(track.uri).uppercase()
                        .ifBlank { track.mimeType?.uppercase() ?: "" },
                ),
            )
        }
    }

    private fun applySearch(query: String) {
        if (query.isBlank()) {
            showTracks(library)
            return
        }
        val needle = LibraryGrouping.normalizeFa(query.lowercase())
        showTracks(
            library.filter {
                LibraryGrouping.normalizeFa(
                    (it.title + " " + it.artistDisplay + " " + it.album).lowercase(),
                ).contains(needle)
            },
        )
    }

    private fun refreshPlaylists() {
        playlistModel.clear()
        playlists.forEach { playlistModel.addElement("${it.name} (${it.tracks.size})") }
    }

    private fun refreshTransport() {
        val current = player.state.value
        val track = current.currentTrack
        nowLabel.text = if (track == null) strings.get("nothing_playing")
        else "${strings.get("now_playing")}: ${track.artistDisplay} — ${track.title}" +
            (current.streamTitle?.let { " · $it" } ?: "") +
            "  ${formatDuration(current.positionMs)} / ${formatDuration(current.durationMs)}"
        nowLabel.foreground = if (current.isPlaying) palette.live else palette.text
        playButton.text = if (current.isPlaying) "⏸" else "▶"
        playButton.toolTipText =
            if (current.isPlaying) strings.get("pause") else strings.get("play")
        if (!sliderFromUser && current.durationMs > 0) {
            positionSlider.value =
                (current.positionMs * 1000 / current.durationMs).toInt().coerceIn(0, 1000)
        }
        current.errorMessage?.let { statusLabel.text = it }
        val queueNames = current.queue.mapIndexed { index, t ->
            (if (index == current.currentIndex) "▶ " else "") + t.title
        }
        if (queueModel.elements().toList() != queueNames) {
            queueModel.clear()
            queueNames.forEach { queueModel.addElement(it) }
        }
    }

    private fun persistState() {
        val current = player.state.value
        state = state.copy(
            queuePaths = current.queue.map { it.uri },
            queueIndex = current.currentIndex,
            queuePositionMs = current.positionMs,
        )
        store.saveState(state)
    }

    private fun chooseFile(save: Boolean, vararg extensions: String): File? {
        val chooser = JFileChooser()
        chooser.fileFilter = FileNameExtensionFilter(
            extensions.joinToString(", "), *extensions,
        )
        val result = if (save) chooser.showSaveDialog(frame) else chooser.showOpenDialog(frame)
        return if (result == JFileChooser.APPROVE_OPTION) chooser.selectedFile else null
    }

    private fun importPlaylist() {
        val file = chooseFile(false, "m3u", "m3u8", "xspf") ?: return
        val playlist = store.readPlaylistFile(file, library)
        store.savePlaylist(playlist)
        playlists = store.loadPlaylists(library)
        refreshPlaylists()
        showTracks(playlist.tracks)
    }

    private fun exportPlaylist() {
        val name = JOptionPane.showInputDialog(
            frame, strings.get("playlist_name"), strings.get("export_playlist"),
            JOptionPane.PLAIN_MESSAGE,
        )?.trim()?.ifEmpty { null } ?: return
        val file = chooseFile(true, "m3u8", "xspf") ?: return
        val tracks = player.state.value.queue.ifEmpty { shownTracks }
        store.exportPlaylist(file, DesktopPlaylist(name, System.currentTimeMillis(), tracks))
        store.savePlaylist(DesktopPlaylist(name, System.currentTimeMillis(), tracks))
        playlists = store.loadPlaylists(library)
        refreshPlaylists()
    }

    private fun importSettings() {
        val file = chooseFile(false, "json") ?: return
        when (val result = store.importSettings(file)) {
            is BackupResult.Ok -> {
                settings = result.value
                rebuild()
            }
            is BackupResult.Failed -> error(strings.get("format_unknown").format(file.name))
        }
    }

    private fun exportSettings() {
        val file = chooseFile(true, "json") ?: return
        store.exportSettings(file, settings)
    }

    private fun importBackup() {
        val file = chooseFile(false, "json") ?: return
        when (val result = store.importBackup(file)) {
            is BackupResult.Ok -> {
                val confirm = JOptionPane.showConfirmDialog(
                    frame, strings.get("confirm_restore"),
                    strings.get("import_backup"), JOptionPane.OK_CANCEL_OPTION,
                )
                if (confirm == JOptionPane.OK_OPTION) {
                    settings = NavoraSettings.fromMap(result.value.settings)
                    val restored = store.restorePlaylists(result.value, library)
                    restored.forEach { store.savePlaylist(it) }
                    playlists = store.loadPlaylists(library)
                    rebuild()
                }
            }
            is BackupResult.Failed -> error(strings.get("format_unknown").format(file.name))
        }
    }

    private fun exportBackup() {
        val file = chooseFile(true, "json") ?: return
        store.exportBackup(file, settings, playlists)
    }

    private fun importTheme() {
        val file = chooseFile(false, "json") ?: return
        when (val result = store.importTheme(file)) {
            is ThemeFileResult.Ok -> {
                settings = settings.copy(activeFileThemeId = result.theme.id)
                rebuild()
            }
            is ThemeFileResult.Failed ->
                error(strings.get("format_unknown").format(file.name))
        }
    }

    private fun error(message: String) {
        JOptionPane.showMessageDialog(
            frame, message, strings.get("error_title"), JOptionPane.ERROR_MESSAGE,
        )
    }


    // ---- batch B: selection, context menu, favorites/rating ----

    private fun selectedTracks(): List<Track> =
        table.selectedRows.toList().mapNotNull { shownTracks.getOrNull(it) }

    private fun trackContextMenu(): JPopupMenu {
        val menu = JPopupMenu()
        val selected = selectedTracks()
        fun add(label: String, action: () -> Unit) {
            menu.add(JMenuItem(label).apply { addActionListener { action() } })
        }
        add(strings.get("ctx_play")) {
            val first = shownTracks.indexOf(selected.first())
            if (first >= 0) player.playQueue(shownTracks, first)
        }
        add(strings.get("ctx_play_next")) {
            selected.reversed().forEach { player.playNext(it) }
        }
        add(strings.get("ctx_add_queue")) {
            selected.forEach { player.addToQueue(it) }
        }
        add(strings.get("ctx_favorite")) {
            val target = !selected.all { it.isFavorite }
            selected.forEach { updateTrackData(it.uri, favorite = target) }
        }
        val rateMenu = JMenu(strings.get("ctx_rate"))
        rateMenu.add(JMenuItem(strings.get("ctx_no_rating")).apply {
            addActionListener { selected.forEach { updateTrackData(it.uri, rating = 0) } }
        })
        for (stars in 1..5) {
            rateMenu.add(JMenuItem("★".repeat(stars)).apply {
                addActionListener {
                    selected.forEach { updateTrackData(it.uri, rating = stars) }
                }
            })
        }
        menu.add(rateMenu)
        add(strings.get("ctx_lyrics")) { selected.firstOrNull()?.let { showLyrics(it) } }
        add(strings.get("ctx_open_folder")) {
            val track = selected.firstOrNull() ?: return@add
            if (!Streams.isStreamUrl(track.uri)) {
                runCatching {
                    Desktop.getDesktop().open(File(track.uri).parentFile)
                }
            }
        }
        return menu
    }

    private fun updateTrackData(uri: String, favorite: Boolean? = null, rating: Int? = null) {
        val current = trackData[uri] ?: DesktopStore.TrackData()
        trackData[uri] = current.copy(
            favorite = favorite ?: current.favorite,
            rating = rating ?: current.rating,
        )
        store.saveTrackData(trackData)
        fun remap(tracks: List<Track>) = tracks.map { track ->
            if (track.uri == uri) {
                track.copy(
                    isFavorite = trackData[uri]?.favorite ?: track.isFavorite,
                    rating = trackData[uri]?.rating ?: track.rating,
                )
            } else {
                track
            }
        }
        library = remap(library)
        val keepSelection = table.selectedRows.toList()
        showTracks(remap(shownTracks))
        keepSelection.forEach { row ->
            if (row in shownTracks.indices) table.addRowSelectionInterval(row, row)
        }
    }

    // ---- batch B: DSP dialog (shared settings, live apply) ----

    private fun dspDialog() {
        val dsp = settings.dsp
        val dialog = JDialog(frame, strings.get("dsp"), false)
        dialog.layout = BorderLayout()
        val panel = JPanel(GridLayout(0, 1, 4, 4))
        panel.background = palette.background

        val enabledBox = JCheckBox(strings.get("dsp_enabled"), dsp.equalizer.enabled)
        panel.add(enabledBox)
        val presetBox = JComboBox(
            EqualizerPreset.entries
                .filter { it != EqualizerPreset.CUSTOM && it != EqualizerPreset.USER }
                .map { it.name }.toTypedArray(),
        )
        presetBox.selectedItem = dsp.equalizer.preset.name
        panel.add(label(strings.get("dsp_preset")))
        panel.add(presetBox)

        // 20 band sliders, -15..+15 dB in 0.5 steps (x2 integer range).
        val bandSliders = EqualizerSettings.BANDS_HZ.mapIndexed { index, hz ->
            val slider = JSlider(
                -30, 30,
                (dsp.equalizer.gainsDb[index] * 2).toInt(),
            )
            slider.toolTipText = "${hz.toInt()} Hz"
            slider
        }
        val bandsPanel = JPanel(GridLayout(1, 20, 2, 2))
        bandsPanel.background = palette.background
        bandSliders.forEach { slider ->
            slider.orientation = JSlider.VERTICAL
            slider.preferredSize = Dimension(28, 160)
            bandsPanel.add(slider)
        }
        panel.add(bandsPanel)

        fun sliderRow(labelKey: String, slider: JSlider): JPanel {
            val row = JPanel(BorderLayout())
            row.background = palette.background
            row.add(label(strings.get(labelKey)), BorderLayout.LINE_START)
            row.add(slider, BorderLayout.CENTER)
            return row
        }
        val preamp = JSlider(-30, 30, (dsp.equalizer.preampDb * 2).toInt())
        panel.add(sliderRow("dsp_preamp", preamp))
        val rgBox = JComboBox(
            arrayOf(strings.get("rg_off"), strings.get("rg_track"), strings.get("rg_album")),
        )
        rgBox.selectedIndex = dsp.replayGainMode.ordinal
        panel.add(label(strings.get("dsp_replaygain")))
        panel.add(rgBox)
        val limiterBox = JCheckBox(strings.get("dsp_limiter"), dsp.limiterEnabled)
        val normalizerBox = JCheckBox(strings.get("dsp_normalizer"), dsp.normalizerEnabled)
        val monoBox = JCheckBox(strings.get("dsp_mono"), dsp.mono)
        panel.add(limiterBox)
        panel.add(normalizerBox)
        panel.add(monoBox)
        val balance = JSlider(-100, 100, (dsp.balance * 100).toInt())
        panel.add(sliderRow("dsp_balance", balance))
        val speed = JSlider(25, 300, (dsp.speed * 100).toInt())
        panel.add(sliderRow("dsp_speed", speed))
        val pitch = JSlider(-12, 12, dsp.pitchSemitones.toInt())
        panel.add(sliderRow("dsp_pitch", pitch))
        val crossfade = JSlider(0, 12, (dsp.crossfadeMs / 1000).toInt())
        panel.add(sliderRow("dsp_crossfade", crossfade))
        panel.add(label(strings.get("dsp_note")))

        fun apply() {
            val preset = runCatching {
                EqualizerPreset.valueOf(presetBox.selectedItem as String)
            }.getOrDefault(EqualizerPreset.FLAT)
            val gains = bandSliders.map { it.value / 2f }
            val eq = dsp.equalizer.copy(
                enabled = enabledBox.isSelected,
                preset = EqualizerPreset.matching(gains) ?: EqualizerPreset.CUSTOM,
                gainsDb = gains,
                preampDb = preamp.value / 2f,
            )
            val updated = dsp.copy(
                equalizer = eq,
                replayGainMode = ReplayGainMode.entries[rgBox.selectedIndex],
                limiterEnabled = limiterBox.isSelected,
                normalizerEnabled = normalizerBox.isSelected,
                mono = monoBox.isSelected,
                balance = balance.value / 100f,
                speed = speed.value / 100f,
                pitchSemitones = pitch.value.toFloat(),
                crossfadeMs = crossfade.value * 1000L,
            )
            settings = settings.withDsp(updated)
            store.saveSettings(settings)
            player.applyDsp(settings.dsp)
        }
        presetBox.addActionListener {
            val preset = runCatching {
                EqualizerPreset.valueOf(presetBox.selectedItem as String)
            }.getOrNull() ?: return@addActionListener
            bandSliders.forEachIndexed { index, slider ->
                slider.value = (preset.gainsDb[index] * 2).toInt()
            }
            apply()
        }
        val applyOnRelease = object : javax.swing.event.ChangeListener {
            override fun stateChanged(e: javax.swing.event.ChangeEvent) {
                val source = e.source as? JSlider ?: return
                if (!source.valueIsAdjusting) apply()
            }
        }
        (bandSliders + listOf(preamp, balance, speed, pitch, crossfade))
            .forEach { it.addChangeListener(applyOnRelease) }
        listOf(enabledBox, limiterBox, normalizerBox, monoBox)
            .forEach { it.addActionListener { apply() } }
        rgBox.addActionListener { apply() }

        dialog.add(JScrollPane(panel), BorderLayout.CENTER)
        dialog.setSize(760, 640)
        dialog.setLocationRelativeTo(frame)
        dialog.isVisible = true
    }

    // ---- batch B: lyrics view (core:lyrics, synced highlight) ----

    private fun showLyrics(track: Track) {
        thread(name = "navora-lyrics", isDaemon = true) {
            val document = DesktopLyrics.load(track)
            SwingUtilities.invokeLater {
                lyricsDocument = document
                lyricsTrackUri = track.uri
                val area = JTextArea(
                    document?.plainText ?: strings.get("lyrics_none"),
                )
                area.isEditable = false
                area.lineWrap = true
                area.background = palette.card
                area.foreground = palette.text
                lyricsArea = area
                val dialog = JDialog(
                    frame,
                    strings.get("lyrics") + " — " + track.title,
                    false,
                )
                dialog.add(JScrollPane(area), BorderLayout.CENTER)
                dialog.setSize(520, 560)
                dialog.setLocationRelativeTo(frame)
                dialog.isVisible = true
            }
        }
    }

    /** Highlights the active synced line; called from the transport timer. */
    private fun refreshLyricsHighlight() {
        val document = lyricsDocument ?: return
        val area = lyricsArea ?: return
        if (!document.isSynced) return
        val current = player.state.value
        if (current.currentTrack?.uri != lyricsTrackUri) return
        val index = document.activeIndex(current.positionMs)
        if (index < 0) return
        var offset = 0
        for (i in 0 until index) offset += document.lines[i].text.length + 1
        val line = document.lines[index].text
        runCatching {
            area.select(offset, offset + line.length)
            area.caretPosition = offset
        }
    }

    // ---- batch B: radio + WebDAV ----

    private fun addStation() {
        val nameField = JTextField()
        val urlField = JTextField()
        val panel = JPanel(GridLayout(0, 1, 4, 4))
        panel.add(label(strings.get("radio_name")))
        panel.add(nameField)
        panel.add(label(strings.get("radio_url")))
        panel.add(urlField)
        val confirm = JOptionPane.showConfirmDialog(
            frame, panel, strings.get("radio_add"), JOptionPane.OK_CANCEL_OPTION,
        )
        if (confirm != JOptionPane.OK_OPTION) return
        val url = urlField.text.trim()
        if (!Streams.isStreamUrl(url)) {
            error(strings.get("format_unknown").format(url))
            return
        }
        val station = RadioStation(nameField.text.trim().ifBlank { url }, url)
        stations = stations + station
        store.saveStations(stations)
        rebuild()
        player.playQueue(listOf(station.toTrack()), 0)
    }

    private fun webDavDialog() {
        val urlField = JTextField("https://")
        val userField = JTextField()
        val passwordField = JPasswordField()
        val panel = JPanel(GridLayout(0, 1, 4, 4))
        panel.add(label(strings.get("webdav_url")))
        panel.add(urlField)
        panel.add(label(strings.get("webdav_user")))
        panel.add(userField)
        panel.add(label(strings.get("webdav_password")))
        panel.add(passwordField)
        val confirm = JOptionPane.showConfirmDialog(
            frame, panel, strings.get("webdav"), JOptionPane.OK_CANCEL_OPTION,
        )
        if (confirm != JOptionPane.OK_OPTION) return
        val url = urlField.text.trim()
        val user = userField.text.trim()
        val password = String(passwordField.password)
        statusLabel.text = strings.get("status_scanning")
        thread(name = "navora-webdav", isDaemon = true) {
            val result = runCatching {
                val entries = WebDav.list(url, user, password)
                WebDav.tracksOf(entries, url)
            }
            SwingUtilities.invokeLater {
                result.onSuccess { tracks ->
                    // Session-only auth, keyed by origin prefix.
                    val origin = runCatching {
                        val uri = java.net.URI(url)
                        "${uri.scheme}://${uri.authority}"
                    }.getOrDefault(url)
                    webDavHeaders[origin] = Streams.basicAuthHeader(user, password)
                    library = (library + tracks).distinctBy { it.uri }
                    showTracks(tracks.ifEmpty { library })
                    statusLabel.text = strings.format("webdav_added", tracks.size)
                }.onFailure { e ->
                    error(strings.format("webdav_failed", e.message ?: ""))
                    statusLabel.text = strings.get("status_ready")
                }
            }
        }
    }

    // ---- batch B: tray, hotkeys, drag-drop ----

    private fun installTray() {
        if (trayIcon != null || !SystemTray.isSupported()) return
        runCatching {
            val image = java.awt.image.BufferedImage(
                16, 16, java.awt.image.BufferedImage.TYPE_INT_ARGB,
            )
            val g = image.createGraphics()
            g.color = palette.live
            g.fillOval(2, 2, 12, 12)
            g.dispose()
            val popup = PopupMenu()
            popup.add(MenuItem(strings.get("tray_show")).apply {
                addActionListener {
                    frame.isVisible = true
                    frame.toFront()
                }
            })
            popup.add(MenuItem(strings.get("play") + " / " + strings.get("pause")).apply {
                addActionListener { player.togglePlayPause() }
            })
            popup.add(MenuItem(strings.get("next")).apply {
                addActionListener { player.next() }
            })
            popup.add(MenuItem(strings.get("previous")).apply {
                addActionListener { player.previous() }
            })
            popup.add(MenuItem(strings.get("tray_exit")).apply {
                addActionListener { exitApp() }
            })
            val icon = TrayIcon(image, strings.get("app_name"), popup)
            icon.isImageAutoSize = true
            icon.addActionListener {
                frame.isVisible = true
                frame.toFront()
            }
            SystemTray.getSystemTray().add(icon)
            trayIcon = icon
        }
    }

    private fun exitApp() {
        persistState()
        store.saveSettings(settings)
        trayIcon?.let { runCatching { SystemTray.getSystemTray().remove(it) } }
        frame.dispose()
        kotlin.system.exitProcess(0)
    }

    /**
     * In-window hotkeys. Global media keys are NOT available in AWT (no
     * native hook without JNI); the tray menu is the anywhere-control.
     * Raw media key codes are also listened for best-effort — some
     * Windows JVMs deliver them to the focused window.
     */
    private fun installHotkeys(component: java.awt.Component) {
        component.isFocusable = true
        val listener = object : KeyAdapter() {
            override fun keyPressed(e: KeyEvent) {
                if (e.source is JTextField) return
                when (e.keyCode) {
                    KeyEvent.VK_SPACE, 179 -> { // space / media play-pause
                        player.togglePlayPause(); e.consume()
                    }
                    KeyEvent.VK_RIGHT -> player.seekForward()
                    KeyEvent.VK_LEFT -> player.seekBackward()
                    KeyEvent.VK_N, 176 -> player.next() // N / media next
                    KeyEvent.VK_P, 177 -> player.previous() // P / media prev
                    178 -> player.stop() // media stop
                }
            }
        }
        frame.addKeyListener(listener)
        component.addKeyListener(listener)
        table.addKeyListener(listener)
    }

    private fun installDropTarget(component: java.awt.Component) {
        DropTarget(component, DnDConstants.ACTION_COPY, object : DropTargetAdapter() {
            override fun drop(event: DropTargetDropEvent) {
                runCatching {
                    event.acceptDrop(DnDConstants.ACTION_COPY)
                    val files = event.transferable
                        .getTransferData(DataFlavor.javaFileListFlavor)
                        as? List<*> ?: return
                    handleDropped(files.filterIsInstance<File>())
                    event.dropComplete(true)
                }.onFailure { event.dropComplete(false) }
            }
        }, true)
    }

    private fun handleDropped(files: List<File>) {
        if (files.isEmpty()) return
        val folders = files.filter { it.isDirectory }
        val loose = files.filter {
            it.isFile && Formats.extensionOf(it) in Formats.libraryExtensions
        }
        if (folders.isNotEmpty()) {
            val roots = folders.map { it.canonicalPath }
                .filter { it !in state.roots }
            if (roots.isNotEmpty()) {
                state = state.copy(roots = state.roots + roots)
                persistState()
            }
            rescan()
        }
        if (loose.isNotEmpty()) {
            thread(name = "navora-drop", isDaemon = true) {
                val tracks = loose.map { LibraryScanner.trackOf(it) }
                SwingUtilities.invokeLater {
                    val merged = store.applyTrackData(tracks)
                    library = (library + merged).distinctBy { it.uri }
                    showTracks(merged)
                    statusLabel.text = strings.format("added_tracks", merged.size)
                }
            }
        }
    }

    private fun formatDuration(ms: Long): String {
        if (ms <= 0) return "--:--"
        val totalSec = ms / 1000
        return "%d:%02d".format(totalSec / 60, totalSec % 60)
    }
}
