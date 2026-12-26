package io.github.asterlywin.navora.desktop

import io.github.asterlywin.navora.core.dspmath.DspSettings
import io.github.asterlywin.navora.core.dspmath.EqualizerPreset
import io.github.asterlywin.navora.core.dspmath.EqualizerSettings
import io.github.asterlywin.navora.core.dspmath.ReplayGainMode
import io.github.asterlywin.navora.core.model.Track
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.File
import kotlin.math.abs
import kotlin.math.sqrt

class DesktopBatchBTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private fun rms(samples: FloatArray): Double {
        if (samples.isEmpty()) return 0.0
        var sum = 0.0
        for (s in samples) sum += s.toDouble() * s
        return sqrt(sum / samples.size)
    }

    private fun chain(settings: DspSettings): DspChain =
        DspChain().apply { configure(settings) }

    @Test
    fun eqBoostsItsBandAndLimiterCapsPeak() {
        val rate = 44_100
        val frames = rate / 2
        // 1 kHz sine, band 10 (1000 Hz) +12 dB.
        val gains = MutableList(20) { 0f }.also { it[10] = 12f }
        val eq = EqualizerSettings(enabled = true, gainsDb = gains)
        val boosted = chain(DspSettings(equalizer = eq))
            .process(sineBlock(frames, 2, rate, 1000.0, 0.25f), frames, 2, rate)
        // Same chain, far off-band (100 Hz): headroom applies to both, so
        // the in-band tone must come out far louder than the off-band one.
        val offBand = chain(DspSettings(equalizer = eq))
            .process(sineBlock(frames, 2, rate, 100.0, 0.25f), frames, 2, rate)
        val settle = rate / 10 * 2
        assertTrue(
            "boosted=${rms(boosted.copyOfRange(settle, boosted.size))} " +
                "offBand=${rms(offBand.copyOfRange(settle, offBand.size))}",
            rms(boosted.copyOfRange(settle, boosted.size)) >
                rms(offBand.copyOfRange(settle, offBand.size)) * 2.0,
        )
        // And a -12 dB cut at the band audibly removes the tone vs flat.
        val cutGains = MutableList(20) { 0f }.also { it[10] = -12f }
        val cut = chain(
            DspSettings(equalizer = EqualizerSettings(enabled = true, gainsDb = cutGains)),
        ).process(sineBlock(frames, 2, rate, 1000.0, 0.25f), frames, 2, rate)
        val flat = chain(DspSettings())
            .process(sineBlock(frames, 2, rate, 1000.0, 0.25f), frames, 2, rate)
        assertTrue(
            rms(cut.copyOfRange(settle, cut.size)) <
                rms(flat.copyOfRange(settle, flat.size)) * 0.5,
        )

        // Limiter: hot signal + preamp boost never passes the ceiling.
        val limited = chain(
            DspSettings(
                equalizer = EqualizerSettings(
                    enabled = true,
                    gainsDb = EqualizerPreset.FLAT.gainsDb,
                    preampDb = 15f,
                ),
                limiterEnabled = true,
                limiterCeilingDb = -6f,
            ),
        ).process(sineBlock(frames, 2, rate, 440.0, 0.9f), frames, 2, rate)
        val peak = limited.maxOf { abs(it) }
        assertTrue("peak=$peak", peak <= 0.51f) // -6 dB = 0.501
    }

    @Test
    fun balanceMonoReplayGainAndNormalizer() {
        val rate = 44_100
        val frames = 4_410
        // Hard-left balance silences the right channel.
        val left = chain(DspSettings(balance = -1f))
            .process(sineBlock(frames, 2, rate, 440.0, 0.5f), frames, 2, rate)
        var rightPeak = 0f
        for (i in 1 until left.size step 2) rightPeak = maxOf(rightPeak, abs(left[i]))
        assertTrue("rightPeak=$rightPeak", rightPeak < 0.01f)

        // Mono: L=+0.5 const, R=-0.5 const -> silence.
        val antiPhase = FloatArray(frames * 2) { if (it % 2 == 0) 0.5f else -0.5f }
        val mono = chain(DspSettings(mono = true))
            .process(antiPhase, frames, 2, rate)
        assertTrue(mono.all { abs(it) < 0.001f })

        // ReplayGain -6 dB halves amplitude.
        val rgChain = chain(DspSettings(replayGainMode = ReplayGainMode.TRACK))
        rgChain.setTrackReplayGain(-6.02f, null, 0.5f, null)
        val rg = rgChain.process(
            sineBlock(frames, 2, rate, 440.0, 0.8f), frames, 2, rate,
        )
        assertTrue("rgPeak=${rg.maxOf { abs(it) }}", rg.maxOf { abs(it) } in 0.35f..0.45f)

        // Normalizer seeded from peak tag lifts a quiet track toward target.
        val normChain = chain(
            DspSettings(normalizerEnabled = true, normalizerTargetDb = -1f),
        )
        normChain.setTrackReplayGain(null, null, 0.1f, null)
        val norm = normChain.process(
            sineBlock(frames, 2, rate, 440.0, 0.1f), frames, 2, rate,
        )
        // Seeded peak 0.1 -> target -1 dB would need +19 dB; the shared
        // normalizer caps lift at +12 dB, so peak lands at ~0.398.
        assertTrue(
            "normPeak=${norm.maxOf { abs(it) }}",
            norm.maxOf { abs(it) } in 0.35f..0.45f,
        )
    }

    @Test
    fun speedAndPitchAreIndependent() {
        val rate = 44_100
        val frames = rate // 1 s
        fun outputFrames(settings: DspSettings): Int {
            val c = chain(settings)
            var total = 0
            var pos = 0
            val input = sineBlock(frames, 2, rate, 440.0, 0.5f)
            while (pos < frames) {
                val chunk = minOf(4_096, frames - pos)
                val block = input.copyOfRange(pos * 2, (pos + chunk) * 2)
                total += c.process(block, chunk, 2, rate).size / 2
                pos += chunk
            }
            total += c.flush(2, rate).size / 2
            return total
        }
        val unity = outputFrames(DspSettings())
        assertEquals(frames, unity)
        val faster = outputFrames(DspSettings(speed = 2f))
        assertTrue("faster=$faster", faster in (frames * 0.42).toInt()..(frames * 0.58).toInt())
        val slower = outputFrames(DspSettings(speed = 0.5f))
        assertTrue("slower=$slower", slower in (frames * 1.8).toInt()..(frames * 2.2).toInt())
        // Pitch +12 semitones at speed 1 keeps duration, doubles frequency:
        // zero crossings roughly double.
        fun zeroCrossings(settings: DspSettings): Int {
            val c = chain(settings)
            val out = c.process(sineBlock(frames, 1, rate, 440.0, 0.5f), frames, 1, rate) +
                c.flush(1, rate)
            var crossings = 0
            for (i in 1 until out.size) {
                if ((out[i - 1] < 0f) != (out[i] < 0f)) crossings++
            }
            return crossings
        }
        val base = zeroCrossings(DspSettings())
        val pitched = zeroCrossings(DspSettings(pitchSemitones = 12f))
        assertTrue("base=$base pitched=$pitched", pitched > base * 1.6)
    }

    @Test
    fun crossfadeEnvelopeIsEqualPower() {
        val rate = 44_100
        val frames = rate / 10
        val fadeIn = chain(DspSettings())
        fadeIn.setFade(0f, 1f, 100, rate)
        val out = fadeIn.process(
            FloatArray(frames * 2) { 1f }, frames, 2, rate,
        )
        assertTrue(out.first() < 0.05f)
        assertTrue(out[out.size / 2] in 0.6f..0.8f) // sin(pi/4) = 0.707
        assertTrue(out.last() > 0.95f)
    }

    @Test
    fun columnSortOrdersAndKeepsUnknownLast() {
        fun track(title: String, duration: Long, rating: Int, fav: Boolean = false) =
            Track(
                id = title.hashCode().toLong(), title = title, artist = "A",
                album = "B", durationMs = duration, uri = "/m/$title.mp3",
                rating = rating, isFavorite = fav,
            )
        val tracks = listOf(
            track("c", 0, 0), track("a", 3000, 5, fav = true), track("b", 1000, 3),
        )
        assertEquals(
            listOf("a", "b", "c"),
            LibrarySort.sort(tracks, LibraryColumn.TITLE, true).map { it.title },
        )
        assertEquals(
            listOf("a", "b", "c"),
            LibrarySort.sort(tracks, LibraryColumn.DURATION, false).map { it.title },
        )
        assertEquals(
            listOf("a", "b", "c"),
            LibrarySort.sort(tracks, LibraryColumn.RATING, false).map { it.title },
        )
        assertEquals(
            "a",
            LibrarySort.sort(tracks, LibraryColumn.FAVORITE, true).first().title,
        )
    }

    @Test
    fun flacTagsDurationAndReplayGain() {
        val file = File(tmp.root, "song.flac")
        file.writeBytes(syntheticFlac())
        val tags = TagReader.read(file)
        assertEquals("Flac Title", tags.title)
        assertEquals("Flac Artist", tags.artist)
        assertEquals(2, tags.trackNumber)
        // STREAMINFO: 44100 Hz, 441000 samples = 10 s.
        assertEquals(10_000L, tags.durationMs)
        assertEquals(-6.5f, tags.replayGainTrackDb!!, 0.01f)
        assertEquals("la la", tags.lyrics)
        // Scanner picks duration/RG up before play; format still refused
        // for desktop playback (tag reading is not decoding).
        val track = LibraryScanner.trackOf(file)
        assertEquals(10_000L, track.durationMs)
        assertTrue(Formats.desktopVerdict("flac") is Formats.Verdict.Refused)
    }

    @Test
    fun oggAndM4aTagsAndDuration() {
        val ogg = File(tmp.root, "song.ogg")
        ogg.writeBytes(syntheticOgg())
        val oggTags = TagReader.read(ogg)
        assertEquals("Ogg Title", oggTags.title)
        assertEquals(5_000L, oggTags.durationMs) // granule 220500 @44100

        val m4a = File(tmp.root, "song.m4a")
        m4a.writeBytes(syntheticM4a())
        val m4aTags = TagReader.read(m4a)
        assertEquals("M4a Title", m4aTags.title)
        assertEquals("M4a Artist", m4aTags.artist)
        assertEquals(3, m4aTags.trackNumber)
        assertEquals(12_000L, m4aTags.durationMs) // mvhd 12000/1000
        assertEquals(-3.25f, m4aTags.replayGainTrackDb!!, 0.01f)
    }

    @Test
    fun mp3TlenReplayGainAndUslt() {
        val file = File(tmp.root, "song.mp3")
        file.writeBytes(syntheticMp3())
        val tags = TagReader.read(file)
        assertEquals("Mp3 Title", tags.title)
        assertEquals(187_000L, tags.durationMs)
        assertEquals(-7.0f, tags.replayGainTrackDb!!, 0.01f)
        assertEquals(0.98f, tags.replayGainTrackPeak!!, 0.001f)
        assertEquals("hello lyrics", tags.lyrics)
    }

    @Test
    fun wavHeaderDurationBeforePlay() {
        val file = File(tmp.root, "tone.wav")
        // 2 s of 8 kHz mono 16-bit silence with LIST INFO title.
        val dataSize = 8000 * 2 * 2
        val out = java.io.ByteArrayOutputStream()
        fun le32(v: Int) {
            out.write(v and 0xFF); out.write((v shr 8) and 0xFF)
            out.write((v shr 16) and 0xFF); out.write((v shr 24) and 0xFF)
        }
        fun le16(v: Int) {
            out.write(v and 0xFF); out.write((v shr 8) and 0xFF)
        }
        out.write("RIFF".toByteArray()); le32(36 + dataSize)
        out.write("WAVEfmt ".toByteArray()); le32(16)
        le16(1); le16(1); le32(8000); le32(16000); le16(2); le16(16)
        out.write("data".toByteArray()); le32(dataSize)
        out.write(ByteArray(dataSize))
        file.writeBytes(out.toByteArray())
        assertEquals(2_000L, TagReader.probeDurationMs(file))
        assertEquals(2_000L, LibraryScanner.trackOf(file).durationMs)
    }

    @Test
    fun icyMetadataStrippedAndTitleParsed() {
        val meta = "StreamTitle='Artist - Song';".toByteArray(Charsets.UTF_8)
        val padded = ByteArray(((meta.size + 15) / 16) * 16)
        meta.copyInto(padded)
        val audio = ByteArray(100) { it.toByte() }
        val stream = java.io.ByteArrayOutputStream()
        stream.write(audio, 0, 50)
        stream.write(padded.size / 16)
        stream.write(padded)
        stream.write(audio, 50, 50)
        var title: String? = null
        val icy = IcyInputStream(
            ByteArrayInputStream(stream.toByteArray()), 50,
        ) { title = it }
        val read = icy.readBytes()
        assertEquals(100, read.size)
        assertTrue(read.contentEquals(audio))
        assertEquals("Artist - Song", title)
    }

    @Test
    fun webDavMultistatusParseAndTracks() {
        val xml = """<?xml version="1.0"?>
            <d:multistatus xmlns:d="DAV:">
              <d:response><d:href>/music/</d:href><d:propstat><d:prop>
                <d:resourcetype><d:collection/></d:resourcetype>
              </d:prop></d:propstat></d:response>
              <d:response><d:href>/music/My%20Song.mp3</d:href><d:propstat><d:prop>
                <d:displayname>My Song.mp3</d:displayname>
                <d:getcontentlength>12345</d:getcontentlength>
                <d:getcontenttype>audio/mpeg</d:getcontenttype>
                <d:resourcetype/>
              </d:prop></d:propstat></d:response>
              <d:response><d:href>/music/cover.jpg</d:href><d:propstat><d:prop>
                <d:resourcetype/>
              </d:prop></d:propstat></d:response>
            </d:multistatus>"""
        val entries = WebDav.parseMultistatus(xml, "https://example.com/music/")
        val tracks = WebDav.tracksOf(entries, "https://example.com/music/")
        assertEquals(1, tracks.size)
        assertEquals("https://example.com/music/My%20Song.mp3", tracks[0].uri)
        assertEquals(12345L, tracks[0].sizeBytes)
    }

    @Test
    fun favoritesRatingAndStationsPersist() {
        val store = DesktopStore(File(tmp.root, "storeB"))
        store.saveTrackData(
            mapOf(
                "/music/a.mp3" to DesktopStore.TrackData(favorite = true, rating = 4),
                "/music/b.mp3" to DesktopStore.TrackData(),
            ),
        )
        val loaded = store.loadTrackData()
        assertEquals(true, loaded["/music/a.mp3"]?.favorite)
        assertEquals(4, loaded["/music/a.mp3"]?.rating)
        assertEquals(null, loaded["/music/b.mp3"]) // empty rows not stored

        store.saveStations(listOf(RadioStation("R", "https://example.com/stream.mp3")))
        assertEquals("R", store.loadStations().single().name)

        val state = DesktopStore.DesktopState(closeToTray = true)
        store.saveState(state)
        assertEquals(true, store.loadState().closeToTray)
    }

    // ------------------------------------------------------ synthetics

    private fun vorbisComment(entries: List<Pair<String, String>>): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        fun le32(v: Int) {
            out.write(v and 0xFF); out.write((v shr 8) and 0xFF)
            out.write((v shr 16) and 0xFF); out.write((v shr 24) and 0xFF)
        }
        le32(0) // vendor
        le32(entries.size)
        for ((key, value) in entries) {
            val bytes = "$key=$value".toByteArray(Charsets.UTF_8)
            le32(bytes.size)
            out.write(bytes)
        }
        return out.toByteArray()
    }

    private fun syntheticFlac(): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        out.write("fLaC".toByteArray())
        // STREAMINFO block (type 0, not last, 34 bytes)
        val info = ByteArray(34)
        val sampleRate = 44_100
        val totalSamples = 441_000L
        info[10] = (sampleRate shr 12).toByte()
        info[11] = (sampleRate shr 4).toByte()
        info[12] = (((sampleRate and 0xF) shl 4) or 0x0).toByte() // + channels/bps bits
        info[13] = ((totalSamples shr 32) and 0x0F).toByte()
        info[14] = (totalSamples shr 24).toByte()
        info[15] = (totalSamples shr 16).toByte()
        info[16] = (totalSamples shr 8).toByte()
        info[17] = totalSamples.toByte()
        out.write(0x00)
        out.write(0); out.write(0); out.write(34)
        out.write(info)
        // Vorbis comment block (type 4, last)
        val comment = vorbisComment(
            listOf(
                "TITLE" to "Flac Title",
                "ARTIST" to "Flac Artist",
                "TRACKNUMBER" to "2",
                "REPLAYGAIN_TRACK_GAIN" to "-6.50 dB",
                "LYRICS" to "la la",
            ),
        )
        out.write(0x80 or 4)
        out.write((comment.size shr 16) and 0xFF)
        out.write((comment.size shr 8) and 0xFF)
        out.write(comment.size and 0xFF)
        out.write(comment)
        return out.toByteArray()
    }

    private fun oggPage(payload: ByteArray, granule: Long, sequence: Int): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        out.write("OggS".toByteArray())
        out.write(0) // version
        out.write(0) // header type
        for (i in 0 until 8) out.write(((granule shr (8 * i)) and 0xFF).toInt())
        out.write(1); out.write(0); out.write(0); out.write(0) // serial
        out.write(sequence); out.write(0); out.write(0); out.write(0)
        out.write(0); out.write(0); out.write(0); out.write(0) // crc (unchecked)
        val segments = ArrayList<Int>()
        var remaining = payload.size
        while (remaining >= 255) {
            segments += 255
            remaining -= 255
        }
        segments += remaining
        out.write(segments.size)
        segments.forEach { out.write(it) }
        out.write(payload)
        return out.toByteArray()
    }

    private fun syntheticOgg(): ByteArray {
        val idHeader = ByteArray(30)
        idHeader[0] = 1
        "vorbis".toByteArray().copyInto(idHeader, 1)
        val rate = 44_100
        idHeader[12] = rate.toByte()
        idHeader[13] = (rate shr 8).toByte()
        idHeader[14] = (rate shr 16).toByte()
        idHeader[15] = (rate shr 24).toByte()
        val commentPacket = byteArrayOf(3) + "vorbis".toByteArray() +
            vorbisComment(listOf("TITLE" to "Ogg Title"))
        return oggPage(idHeader, 0, 0) +
            oggPage(commentPacket, 0, 1) +
            oggPage(ByteArray(10), 220_500, 2)
    }

    private fun atom(type: String, payload: ByteArray): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        val size = payload.size + 8
        out.write((size shr 24) and 0xFF); out.write((size shr 16) and 0xFF)
        out.write((size shr 8) and 0xFF); out.write(size and 0xFF)
        out.write(type.toByteArray(Charsets.ISO_8859_1))
        out.write(payload)
        return out.toByteArray()
    }

    private fun mp4Data(text: String): ByteArray =
        atom(
            "data",
            byteArrayOf(0, 0, 0, 1, 0, 0, 0, 0) + text.toByteArray(Charsets.UTF_8),
        )

    private fun syntheticM4a(): ByteArray {
        val mvhd = ByteArray(20)
        // version 0: timescale at 12, duration at 16
        mvhd[14] = (1000 shr 8).toByte(); mvhd[15] = 1000.toByte()
        mvhd[16] = (12_000 shr 24).toByte(); mvhd[17] = (12_000 shr 16).toByte()
        mvhd[18] = (12_000 shr 8).toByte(); mvhd[19] = 12_000.toByte()
        val trknData = atom(
            "data",
            byteArrayOf(0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 3, 0, 10),
        )
        val freeform = atom(
            "----",
            atom("mean", byteArrayOf(0, 0, 0, 0) + "com.apple.iTunes".toByteArray()) +
                atom(
                    "name",
                    byteArrayOf(0, 0, 0, 0) + "replaygain_track_gain".toByteArray(),
                ) +
                mp4Data("-3.25 dB"),
        )
        val ilst = atom(
            "ilst",
            atom("©nam", mp4Data("M4a Title")) +
                atom("©ART", mp4Data("M4a Artist")) +
                atom("trkn", trknData) +
                freeform,
        )
        val meta = atom("meta", byteArrayOf(0, 0, 0, 0) + ilst)
        val moov = atom("moov", atom("mvhd", mvhd) + atom("udta", meta))
        val ftyp = atom("ftyp", "M4A ".toByteArray() + ByteArray(8))
        return ftyp + moov
    }

    private fun syntheticMp3(): ByteArray {
        fun frame(id: String, payload: ByteArray): ByteArray {
            val out = java.io.ByteArrayOutputStream()
            out.write(id.toByteArray(Charsets.US_ASCII))
            out.write((payload.size shr 24) and 0xFF)
            out.write((payload.size shr 16) and 0xFF)
            out.write((payload.size shr 8) and 0xFF)
            out.write(payload.size and 0xFF)
            out.write(0); out.write(0) // flags
            out.write(payload)
            return out.toByteArray()
        }
        fun textFrame(id: String, text: String) =
            frame(id, byteArrayOf(3) + text.toByteArray(Charsets.UTF_8))
        fun txxx(desc: String, value: String) = frame(
            "TXXX",
            byteArrayOf(3) + desc.toByteArray(Charsets.UTF_8) + byteArrayOf(0) +
                value.toByteArray(Charsets.UTF_8),
        )
        val body = textFrame("TIT2", "Mp3 Title") +
            textFrame("TLEN", "187000") +
            txxx("replaygain_track_gain", "-7.00 dB") +
            txxx("replaygain_track_peak", "0.980000") +
            frame(
                "USLT",
                byteArrayOf(3) + "eng".toByteArray() + byteArrayOf(0) +
                    "hello lyrics".toByteArray(Charsets.UTF_8),
            )
        val header = java.io.ByteArrayOutputStream()
        header.write("ID3".toByteArray())
        header.write(3); header.write(0); header.write(0)
        // synchsafe size
        header.write((body.size shr 21) and 0x7F)
        header.write((body.size shr 14) and 0x7F)
        header.write((body.size shr 7) and 0x7F)
        header.write(body.size and 0x7F)
        return header.toByteArray() + body + ByteArray(64)
    }
}
