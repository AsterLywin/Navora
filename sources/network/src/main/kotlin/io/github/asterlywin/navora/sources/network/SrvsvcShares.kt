package io.github.asterlywin.navora.sources.network

import java.io.ByteArrayOutputStream

/**
 * SMB share enumeration over the IPC$ `srvsvc` named pipe (audit 20).
 *
 * SMBJ has no srvsvc client, so this is a minimal, bounded DCE/RPC
 * implementation of MS-SRVS NetShareEnumAll (opnum 15, level 1):
 * a bind PDU, one request PDU, and a defensive NDR parser for the
 * response. Read-only; any protocol surprise returns null and the UI
 * keeps the manual share-name field. The parser is pure and unit
 * tested with synthetic PDUs; live-server behaviour needs a real NAS.
 */
object SrvsvcShares {

    private const val MAX_ENTRIES = 4_096
    private const val MAX_NAME_CHARS = 1_024
    private const val MAX_PDU_BYTES = 4 * 1024 * 1024

    /** One enumerated share: name + MS-SRVS share type. */
    data class Share(val name: String, val type: Long) {
        /**
         * Usable disk tree share: STYPE_DISKTREE without the
         * STYPE_SPECIAL flag (0x80000000, set on ADMIN$/C$ defaults).
         * Hidden user shares (name ending $) are included.
         */
        val isDisk: Boolean
            get() = type and 0xFFL == 0L && type and 0x8000_0000L == 0L
    }

    // srvsvc interface UUID 4b324fc8-1670-01d3-1278-5a47bf6ee188 v3.0,
    // NDR transfer syntax 8a885d04-1ceb-11c9-9fe8-08002b104860 v2.
    private val SRVSVC_UUID = byteArrayOf(
        0xC8.toByte(), 0x4F, 0x32, 0x4B, 0x70, 0x16, 0xD3.toByte(), 0x01,
        0x12, 0x78, 0x5A, 0x47, 0xBF.toByte(), 0x6E, 0xE1.toByte(),
        0x88.toByte(),
    )
    private val NDR_UUID = byteArrayOf(
        0x04, 0x5D, 0x88.toByte(), 0x8A.toByte(), 0xEB.toByte(), 0x1C,
        0xC9.toByte(), 0x11, 0x9F.toByte(), 0xE8.toByte(), 0x08, 0x00,
        0x2B, 0x10, 0x48, 0x60,
    )

    /** DCE/RPC bind PDU for the srvsvc interface. */
    fun bindPdu(callId: Int = 1): ByteArray {
        val body = ByteArrayOutputStream()
        body.le16(4_280) // max transmit fragment
        body.le16(4_280) // max receive fragment
        body.le32(0) // association group
        body.write(1) // context elements
        body.write(0) // reserved
        body.le16(0) // reserved2
        body.le16(0) // context id
        body.write(1) // transfer syntaxes
        body.write(0) // reserved
        body.write(SRVSVC_UUID)
        body.le16(3) // interface major
        body.le16(0) // interface minor
        body.write(NDR_UUID)
        body.le16(2) // transfer syntax major
        body.le16(0) // transfer syntax minor
        return pdu(type = 11, callId = callId, body = body.toByteArray())
    }

    /** NetShareEnumAll(level 1) request PDU for [serverName]. */
    fun enumRequestPdu(serverName: String, callId: Int = 2): ByteArray {
        val stub = ByteArrayOutputStream()
        // [in, unique, string] ServerName
        stub.le32(0x0002_0000) // referent id
        writeNdrString(stub, serverName.take(255))
        // [in] Level
        stub.le32(1)
        // [in, out] InfoStruct: level + union pointer + empty container
        stub.le32(1)
        stub.le32(0x0002_0004) // union referent
        stub.le32(0) // EntriesRead
        stub.le32(0) // Buffer = NULL
        // [in] PreferedMaximumLength
        stub.le32(0xFFFF_FFFFL)
        // [in, out, unique] ResumeHandle
        stub.le32(0x0002_0008) // referent
        stub.le32(0)
        val body = ByteArrayOutputStream()
        body.le32(stub.size().toLong()) // allocation hint
        body.le16(0) // context id
        body.le16(15) // opnum NetShareEnumAll
        body.write(stub.toByteArray())
        return pdu(type = 0, callId = callId, body = body.toByteArray())
    }

    /** True when [response] is a bind acknowledgement (PDU type 12). */
    fun isBindAck(response: ByteArray): Boolean =
        response.size >= 16 && response[2].toInt() and 0xFF == 12

    /**
     * Parses a NetShareEnumAll response PDU into shares, or null on
     * any structural problem / non-zero API status.
     */
    fun parseEnumResponse(response: ByteArray): List<Share>? {
        if (response.size < 24 || response.size > MAX_PDU_BYTES) return null
        if (response[2].toInt() and 0xFF != 2) return null // response PDU
        val reader = NdrReader(response, offset = 24)
        // InfoStruct: Level, union pointer, container.
        val level = reader.le32() ?: return null
        if (level != 1L) return null
        val unionRef = reader.le32() ?: return null
        if (unionRef == 0L) return null
        val entriesRead = reader.le32() ?: return null
        if (entriesRead < 0 || entriesRead > MAX_ENTRIES) return null
        val bufferRef = reader.le32() ?: return null
        val count = entriesRead.toInt()
        if (count == 0) {
            // Still must carry TotalEntries + status; accept empty list
            // only when the tail parses and status is success.
            return if (tailIsSuccess(reader, hasResume = true)) {
                emptyList()
            } else {
                null
            }
        }
        if (bufferRef == 0L) return null
        // SHARE_INFO_1 array: netname ptr, type, remark ptr per entry.
        val types = LongArray(count)
        val nameRefs = LongArray(count)
        val remarkRefs = LongArray(count)
        for (i in 0 until count) {
            nameRefs[i] = reader.le32() ?: return null
            types[i] = reader.le32() ?: return null
            remarkRefs[i] = reader.le32() ?: return null
        }
        // Deferred strings in pointer order: name, remark, name, ...
        val shares = ArrayList<Share>(count)
        for (i in 0 until count) {
            val name = if (nameRefs[i] != 0L) {
                reader.ndrString() ?: return null
            } else {
                ""
            }
            if (remarkRefs[i] != 0L) {
                reader.ndrString() ?: return null
            }
            if (name.isNotEmpty() && name.none { it < ' ' }) {
                shares.add(Share(name.take(255), types[i]))
            }
        }
        if (!tailIsSuccess(reader, hasResume = true)) return null
        return shares
    }

    /** TotalEntries, ResumeHandle (ptr + value), API status == 0. */
    private fun tailIsSuccess(reader: NdrReader, hasResume: Boolean): Boolean {
        reader.le32() ?: return false // TotalEntries
        if (hasResume) {
            val resumeRef = reader.le32() ?: return false
            if (resumeRef != 0L) reader.le32() ?: return false
        }
        val status = reader.le32() ?: return false
        return status == 0L
    }

    private fun pdu(type: Int, callId: Int, body: ByteArray): ByteArray {
        val out = ByteArrayOutputStream(16 + body.size)
        out.write(5) // rpc version
        out.write(0) // minor
        out.write(type)
        out.write(0x03) // first + last fragment
        out.write(byteArrayOf(0x10, 0, 0, 0)) // little-endian NDR
        out.le16(16 + body.size)
        out.le16(0) // auth length
        out.le32(callId.toLong())
        out.write(body)
        return out.toByteArray()
    }

    private fun writeNdrString(out: ByteArrayOutputStream, value: String) {
        val chars = value.length + 1 // NUL terminator
        out.le32(chars.toLong()) // max count
        out.le32(0) // offset
        out.le32(chars.toLong()) // actual count
        for (ch in value) out.le16(ch.code)
        out.le16(0)
        // Pad to a 4-byte boundary.
        val written = chars * 2
        repeat((4 - written % 4) % 4) { out.write(0) }
    }

    private fun ByteArrayOutputStream.le16(value: Int) {
        write(value and 0xFF)
        write((value ushr 8) and 0xFF)
    }

    private fun ByteArrayOutputStream.le32(value: Long) {
        for (i in 0 until 4) write(((value ushr (8 * i)) and 0xFF).toInt())
    }

    private class NdrReader(
        private val bytes: ByteArray,
        private var offset: Int,
    ) {
        fun le32(): Long? {
            if (offset + 4 > bytes.size) return null
            var value = 0L
            for (i in 0 until 4) {
                value = value or
                    ((bytes[offset + i].toLong() and 0xFF) shl (8 * i))
            }
            offset += 4
            return value
        }

        /** Conformant varying UTF-16 string with 4-byte tail padding. */
        fun ndrString(): String? {
            val maxCount = le32() ?: return null
            val stringOffset = le32() ?: return null
            val actualCount = le32() ?: return null
            if (maxCount < 0 || maxCount > MAX_NAME_CHARS + 1 ||
                stringOffset != 0L || actualCount < 0 ||
                actualCount > maxCount
            ) {
                return null
            }
            val byteCount = (actualCount * 2).toInt()
            if (offset + byteCount > bytes.size) return null
            val chars = CharArray(actualCount.toInt())
            for (i in chars.indices) {
                val at = offset + i * 2
                chars[i] = ((bytes[at].toInt() and 0xFF) or
                    ((bytes[at + 1].toInt() and 0xFF) shl 8)).toChar()
            }
            offset += byteCount
            offset += (4 - byteCount % 4) % 4
            if (offset > bytes.size) return null
            return String(chars).trimEnd('\u0000')
        }
    }
}
