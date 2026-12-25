package io.github.asterlywin.navora.desktop

import io.github.asterlywin.navora.core.domain.LibraryGrouping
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
import java.awt.event.MouseAdapter
import java.awt.event.MouseEvent
import java.awt.geom.Path2D
import java.io.File
import javax.swing.BorderFactory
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
        if (state.roots.isNotEmpty()) rescan(restoreQueue = true)
    }

    private fun buildFrame() {
        frame = JFrame(strings.get("app_name"))
        frame.defaultCloseOperation = JFrame.EXIT_ON_CLOSE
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
                strings.get("col_title"), strings.get("col_artist"),
                strings.get("col_album"), strings.get("col_duration"),
                strings.get("col_format"),
            ), 0,
        ) {
            override fun isCellEditable(row: Int, column: Int) = false
        }
        table = JTable(tableModel)
        table.setSelectionMode(ListSelectionModel.SINGLE_SELECTION)
        table.background = palette.card
        table.foreground = palette.text
        table.gridColor = palette.border
        table.rowHeight = 24
        table.addMouseListener(object : MouseAdapter() {
            override fun mouseClicked(e: MouseEvent) {
                if (e.clickCount == 2) {
                    val row = table.selectedRow
                    if (row in shownTracks.indices) player.playQueue(shownTracks, row)
                }
            }
        })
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

        Timer(400) { refreshTransport() }.start()
        frame.addWindowListener(object : java.awt.event.WindowAdapter() {
            override fun windowClosing(e: java.awt.event.WindowEvent) {
                persistState()
                store.saveSettings(settings)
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
        bar.add(libraryMenu)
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
                library = result.tracks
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
                    track.title, track.artistDisplay, track.album,
                    formatDuration(track.durationMs),
                    Formats.extensionOfName(track.uri).uppercase(),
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

    private fun formatDuration(ms: Long): String {
        if (ms <= 0) return "--:--"
        val totalSec = ms / 1000
        return "%d:%02d".format(totalSec / 60, totalSec % 60)
    }
}
