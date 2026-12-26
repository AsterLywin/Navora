package io.github.asterlywin.navora.sources.network

import com.hierynomus.msdtyp.AccessMask
import com.hierynomus.msfscc.FileAttributes
import com.hierynomus.mssmb2.SMB2CreateDisposition
import com.hierynomus.mssmb2.SMB2ShareAccess
import com.hierynomus.mssmb2.SMBApiException
import com.hierynomus.smbj.SMBClient
import com.hierynomus.smbj.SmbConfig
import com.hierynomus.smbj.auth.AuthenticationContext
import com.hierynomus.mssmb2.SMB2ImpersonationLevel
import com.hierynomus.smbj.share.DiskShare
import com.hierynomus.smbj.share.PipeShare
import java.io.InputStream
import java.util.EnumSet
import java.util.concurrent.TimeUnit

/**
 * SMB2 browsing/streaming via SMBJ (Apache-2.0, credited in NOTICE).
 * The share name is the first segment of the source base path
 * ("Music" or "Music/sub/dir"). Share enumeration runs NetShareEnumAll
 * over the IPC$ srvsvc pipe ([SrvsvcShares], audit 20); when the server
 * refuses it, the manual share-name field remains the fallback.
 */
class SmbNetworkClient(
    override val config: NetworkSourceConfig,
    private val password: String?,
    private val timeoutMs: Int,
    private val proxy: io.github.asterlywin.navora.core.model.ProxyConfig =
        io.github.asterlywin.navora.core.model.ProxyConfig(),
    private val proxyPassword: String? = null,
) : NetworkClient {

    override suspend fun list(path: String): Result<List<NetworkEntry>> = networkCall {
        val relative = requireCleanPath(path)
        withShare { share, baseDir ->
            val dir = joinPath(baseDir, relative).replace('/', '\\')
            val entries = try {
                share.list(dir)
            } catch (e: Exception) {
                throw mapSmbError(e)
            }
            entries
                .filter {
                    it.fileName != "." && it.fileName != ".." &&
                        it.fileName.none { ch -> ch == '/' || ch == '\\' || ch < ' ' }
                }
                .take(MAX_ENTRIES)
                .map { info ->
                    NetworkEntry(
                        name = info.fileName.take(512),
                        path = joinPath(relative, info.fileName),
                        isDirectory = info.fileAttributes and
                            FileAttributes.FILE_ATTRIBUTE_DIRECTORY.value != 0L,
                        sizeBytes = info.endOfFile.coerceAtLeast(0L),
                        modifiedMs = runCatching { info.lastWriteTime.toEpochMillis() }
                            .getOrDefault(0L),
                    )
                }
                .sortedBy { (if (it.isDirectory) "0" else "1") + it.name.lowercase() }
        }
    }

    /**
     * Lists disk shares via srvsvc NetShareEnumAll on IPC$. Bounded:
     * one bind + one request transact, response capped by the parser.
     */
    override suspend fun listShares(): Result<List<String>> = networkCall {
        val client = SMBClient(smbConfig())
        try {
            val connection = client.connect(config.host, config.port)
            val session = connection.authenticate(authContext())
            val pipeShare = session.connectShare("IPC$") as? PipeShare
                ?: throw NetworkException(
                    NetworkErrorKind.PROTOCOL, "IPC$ is not a pipe share",
                )
            try {
                val pipe = pipeShare.open(
                    "srvsvc",
                    SMB2ImpersonationLevel.Impersonation,
                    EnumSet.of(
                        AccessMask.GENERIC_READ, AccessMask.GENERIC_WRITE,
                    ),
                    null,
                    SMB2ShareAccess.ALL,
                    SMB2CreateDisposition.FILE_OPEN,
                    null,
                )
                try {
                    val bindAck = pipe.transact(SrvsvcShares.bindPdu())
                    if (!SrvsvcShares.isBindAck(bindAck)) {
                        throw NetworkException(
                            NetworkErrorKind.PROTOCOL,
                            "srvsvc bind refused",
                        )
                    }
                    val response = pipe.transact(
                        SrvsvcShares.enumRequestPdu(config.host),
                    )
                    val shares = SrvsvcShares.parseEnumResponse(response)
                        ?: throw NetworkException(
                            NetworkErrorKind.PROTOCOL,
                            "srvsvc share enumeration failed",
                        )
                    shares.filter { it.isDisk }.map { it.name }
                        .distinct().sortedBy { it.lowercase() }
                } finally {
                    runCatching { pipe.close() }
                }
            } finally {
                runCatching { pipeShare.close() }
            }
        } catch (e: Exception) {
            throw mapSmbError(e)
        } finally {
            runCatching { client.close() }
        }
    }

    override fun openStream(path: String, offset: Long): OpenedStream {
        val relative = requireCleanPath(path)
        val (client, share, baseDir) = try {
            connectShare()
        } catch (e: Exception) {
            throw mapSmbError(e)
        }
        try {
            val filePath = joinPath(baseDir, relative).replace('/', '\\')
            val length = runCatching {
                share.getFileInformation(filePath).standardInformation.endOfFile
            }.getOrDefault(-1L)
            val file = share.openFile(
                filePath,
                EnumSet.of(AccessMask.GENERIC_READ),
                null,
                SMB2ShareAccess.ALL,
                SMB2CreateDisposition.FILE_OPEN,
                null,
            )
            val stream = object : InputStream() {
                private var position = offset.coerceAtLeast(0L)
                private val single = ByteArray(1)

                override fun read(): Int {
                    val read = read(single, 0, 1)
                    return if (read < 0) -1 else single[0].toInt() and 0xFF
                }

                override fun read(buffer: ByteArray, off: Int, len: Int): Int {
                    if (len == 0) return 0
                    val read = try {
                        file.read(buffer, position, off, len)
                    } catch (e: Exception) {
                        throw mapSmbError(e)
                    }
                    if (read > 0) position += read
                    return read
                }

                override fun skip(count: Long): Long {
                    // Default InputStream.skip reads byte-by-byte: one SMB
                    // round trip per byte. Seeking is just position math.
                    if (count <= 0) return 0L
                    position += count
                    return count
                }

                override fun close() {
                    runCatching { file.close() }
                }
            }
            return OpenedStream(stream, length) {
                runCatching { share.close() }
                runCatching { client.close() }
            }
        } catch (e: Exception) {
            runCatching { share.close() }
            runCatching { client.close() }
            throw mapSmbError(e)
        }
    }

    private fun <T> withShare(block: (DiskShare, String) -> T): T {
        val (client, share, baseDir) = connectShare()
        try {
            return block(share, baseDir)
        } finally {
            runCatching { share.close() }
            runCatching { client.close() }
        }
    }

    /** Returns (client, share, baseDirWithinShare). Caller closes share+client. */
    private fun connectShare(): Triple<SMBClient, DiskShare, String> {
        val base = config.basePath.trim('/')
        val shareName = base.substringBefore('/')
        if (shareName.isBlank()) {
            throw NetworkException(
                NetworkErrorKind.INVALID,
                "SMB share name is required in the base path",
            )
        }
        val baseDir = base.substringAfter('/', "")
        val client = SMBClient(smbConfig())
        try {
            val connection = client.connect(config.host, config.port)
            val session = connection.authenticate(authContext())
            val share = session.connectShare(shareName) as? DiskShare
                ?: throw NetworkException(
                    NetworkErrorKind.PROTOCOL,
                    "Share is not a disk share",
                )
            return Triple(client, share, baseDir)
        } catch (e: Exception) {
            runCatching { client.close() }
            throw mapSmbError(e)
        }
    }

    private fun smbConfig(): SmbConfig = SmbConfig.builder()
        .withTimeout(timeoutMs.toLong(), TimeUnit.MILLISECONDS)
        .withSoTimeout(timeoutMs)
        .withDfsEnabled(false)
        // SMBJ asks its SocketFactory for a connected socket; ours
        // tunnels through the proxy. bypassLocal (the default) keeps
        // the usual LAN NAS direct, with SMBJ's own factory.
        .apply {
            if (proxy.shouldProxy(config.host)) {
                withSocketFactory(
                    ProxySocketFactory(proxy, proxyPassword, timeoutMs),
                )
            }
        }
        .build()

    private fun authContext(): AuthenticationContext {
        val rawUser = config.username.trim()
        if (rawUser.isEmpty()) return AuthenticationContext.guest()
        // Accept DOMAIN\user and user@domain forms.
        val (domain, user) = when {
            '\\' in rawUser -> rawUser.substringBefore('\\') to rawUser.substringAfter('\\')
            '@' in rawUser -> rawUser.substringAfter('@') to rawUser.substringBefore('@')
            else -> "" to rawUser
        }
        return AuthenticationContext(user, password.orEmpty().toCharArray(), domain)
    }

    private fun mapSmbError(error: Throwable): NetworkException {
        if (error is NetworkException) return error
        if (error is SMBApiException) {
            return when (error.status) {
                com.hierynomus.mserref.NtStatus.STATUS_LOGON_FAILURE,
                com.hierynomus.mserref.NtStatus.STATUS_ACCESS_DENIED,
                com.hierynomus.mserref.NtStatus.STATUS_LOGON_TYPE_NOT_GRANTED,
                -> NetworkException(NetworkErrorKind.AUTH, "SMB authentication failed", error)
                com.hierynomus.mserref.NtStatus.STATUS_OBJECT_NAME_NOT_FOUND,
                com.hierynomus.mserref.NtStatus.STATUS_OBJECT_PATH_NOT_FOUND,
                com.hierynomus.mserref.NtStatus.STATUS_BAD_NETWORK_NAME,
                com.hierynomus.mserref.NtStatus.STATUS_BAD_NETWORK_PATH,
                -> NetworkException(NetworkErrorKind.NOT_FOUND, "SMB path not found", error)
                else -> NetworkException(
                    NetworkErrorKind.PROTOCOL,
                    "SMB error ${error.status}",
                    error,
                )
            }
        }
        return mapNetworkError(error)
    }

    private companion object {
        const val MAX_ENTRIES = 5000
    }
}
