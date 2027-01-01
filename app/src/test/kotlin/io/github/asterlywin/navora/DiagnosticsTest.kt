package io.github.asterlywin.navora

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Diagnostic report: counts and versions only, log lines redacted. */
class DiagnosticsTest {

    private fun input(logLines: List<String>) = DiagnosticReportInput(
        appVersionName = "0.7.0",
        appVersionCode = 7,
        androidRelease = "14",
        androidSdk = 34,
        deviceManufacturer = "Xiaomi",
        deviceModel = "Redmi 9",
        timestampIso = "2027-01-01T12:00:00Z",
        counts = DiagnosticCounts(
            tracks = 120, playlists = 3, bookmarks = 5, favorites = 9,
        ),
        logLines = logLines,
    )

    @Test
    fun `report carries versions device timestamp and counts only`() {
        val report = formatDiagnosticReport(input(emptyList()))
        assertTrue(report.contains("App: 0.7.0 (7)"))
        assertTrue(report.contains("Android: 14 (API 34)"))
        assertTrue(report.contains("Device: Xiaomi Redmi 9"))
        assertTrue(report.contains("2027-01-01T12:00:00Z"))
        assertTrue(report.contains("Tracks: 120"))
        assertTrue(report.contains("Playlists: 3"))
        assertTrue(report.contains("Bookmarks: 5"))
        assertTrue(report.contains("Favorites: 9"))
        assertTrue(report.contains("(none available)"))
    }

    @Test
    fun `unknown counts stay unknown instead of guessing`() {
        val report = formatDiagnosticReport(
            input(emptyList()).copy(counts = DiagnosticCounts()),
        )
        assertTrue(report.contains("Tracks: unknown"))
        assertTrue(report.contains("Favorites: unknown"))
    }

    @Test
    fun `log lines lose uris paths hosts secrets and quoted titles`() {
        val report = formatDiagnosticReport(
            input(
                listOf(
                    "E/NavoraApp: open failed content://media/external/audio/42",
                    "W/TagEditor: write /storage/emulated/0/Music/secret song.mp3 failed",
                    "E/Net: connect 192.168.1.10:445 refused, host nas.local:8080",
                    "W/Auth: password=hunter2 token: abcdefghijklmnopqrstuvwxyz0123456789ABCD",
                    "I/Player: playing \"My Private Song Title\" now",
                    "E/Backup: read C:\\Users\\someone\\backup.json failed",
                    "W/Mail: user someone@example.com bounced",
                ),
            ),
        )
        listOf(
            "content://", "/storage/", "secret song", "192.168.1.10",
            "nas.local", "hunter2", "My Private Song Title",
            "C:\\Users", "someone@example.com",
        ).forEach { secret ->
            assertFalse("leaked: $secret", report.contains(secret))
        }
        // The useful skeleton of each line survives.
        assertTrue(report.contains("E/NavoraApp: open failed"))
        assertTrue(report.contains("connect"))
        assertTrue(report.contains("<redacted-uri>"))
        assertTrue(report.contains("<redacted-path>"))
        assertTrue(report.contains("<redacted-host>"))
    }

    @Test
    fun `log lines are capped in count and length`() {
        val many = (1..250).map { "I/Tag: line $it" } +
            listOf("I/Tag: " + "x".repeat(500))
        val report = formatDiagnosticReport(input(many))
        val logSection = report.substringAfter("Recent app log lines")
        val kept = logSection.lines().filter { it.startsWith("I/Tag:") }
        assertEquals(DIAGNOSTIC_MAX_LOG_LINES, kept.size)
        assertTrue(kept.all { it.length <= DIAGNOSTIC_MAX_LINE_CHARS })
        // Newest lines win.
        assertTrue(kept.last().startsWith("I/Tag: <redacted"))
    }

    @Test
    fun `plain wording and numbers survive redaction`() {
        assertEquals(
            "W/UpdateManager: Update check HTTP 404 after 3 tries",
            redactDiagnosticLine(
                "W/UpdateManager: Update check HTTP 404 after 3 tries",
            ),
        )
    }
}
