package tv.kinevo.player.network

import com.hierynomus.msdtyp.AccessMask
import com.hierynomus.msfscc.FileAttributes
import com.hierynomus.mssmb2.SMB2CreateDisposition
import com.hierynomus.mssmb2.SMB2CreateOptions
import com.hierynomus.mssmb2.SMB2ShareAccess
import com.hierynomus.smbj.SMBClient
import com.hierynomus.smbj.SmbConfig
import com.hierynomus.smbj.auth.AuthenticationContext
import com.hierynomus.smbj.connection.Connection
import com.hierynomus.smbj.session.Session
import com.hierynomus.smbj.share.DiskShare
import java.util.EnumSet
import java.util.concurrent.TimeUnit

/**
 * Explorador y lector SMBv2/SMBv3 directo basado en smbj.
 * Reutiliza la sesión activa durante la reproducción y lee por offset exacto sin copiar archivos.
 */
object SmbBrowserClient {

    private fun createClient(): SMBClient {
        val config = SmbConfig.builder()
            .withTimeout(15, TimeUnit.SECONDS)
            .withSoTimeout(25, TimeUnit.SECONDS)
            .withDfsEnabled(false)
            .build()
        return SMBClient(config)
    }

    private fun authContext(server: NetworkServer): AuthenticationContext = when {
        server.username.isBlank() -> AuthenticationContext.guest()
        else -> AuthenticationContext(server.username, server.password.toCharArray(), server.domain)
    }

    private fun normalizeSharePath(raw: String): String =
        raw.trim().trim('/').replace('/', '\\')

    fun listDirectory(server: NetworkServer, relativePath: String): List<BrowserEntry> {
        val shareName = server.sharePath.trim().trim('/', '\\')
        val cleanDir = normalizeSharePath(relativePath)
        createClient().use { client ->
            val port = if (server.port > 0) server.port else 445
            client.connect(server.host, port).use { connection ->
                val session = connection.authenticate(authContext(server))
                (session.connectShare(shareName) as DiskShare).use { share ->
                    val items = share.list(cleanDir)
                    return items.mapNotNull { info ->
                        val name = info.fileName
                        if (name == "." || name == "..") return@mapNotNull null
                        val isDir = (info.fileAttributes and FileAttributes.FILE_ATTRIBUTE_DIRECTORY.value) != 0L
                        val isVid = !isDir && MediaFormats.isVideo(name)
                        val isSub = !isDir && MediaFormats.isSubtitle(name)
                        if (!isDir && !isVid && !isSub) return@mapNotNull null
                        val childPath = if (cleanDir.isEmpty()) name else "$cleanDir\\$name"
                        BrowserEntry(
                            name = name,
                            path = childPath,
                            isDirectory = isDir,
                            sizeBytes = if (isDir) 0L else info.endOfFile,
                            isVideo = isVid,
                            isSubtitle = isSub
                        )
                    }.sortedWith(compareBy({ !it.isDirectory }, { it.name.lowercase() }))
                }
            }
        }
    }

    fun createStreamSource(server: NetworkServer, entry: BrowserEntry): RangeStreamSource {
        val shareName = server.sharePath.trim().trim('/', '\\')
        val port = if (server.port > 0) server.port else 445
        val remotePath = normalizeSharePath(entry.path)
        val shareAccess = EnumSet.of(
            SMB2ShareAccess.FILE_SHARE_READ,
            SMB2ShareAccess.FILE_SHARE_WRITE,
            SMB2ShareAccess.FILE_SHARE_DELETE
        )

        return object : RangeStreamSource {
            private val lock = Any()
            private var client: SMBClient? = null
            private var connection: Connection? = null
            private var session: Session? = null
            private var share: DiskShare? = null

            override val fileName: String = entry.name
            override val contentType: String = MediaFormats.mimeFor(entry.name)
            override val length: Long = entry.sizeBytes

            private fun resetConnectionLocked() {
                runCatching { share?.close() }
                runCatching { session?.close() }
                runCatching { connection?.close() }
                runCatching { client?.close() }
                share = null
                session = null
                connection = null
                client = null
            }

            private fun ensureShareLocked(): DiskShare {
                share?.let { existing ->
                    if (existing.isConnected) return existing
                    resetConnectionLocked()
                }
                val newClient = createClient()
                val newConn = newClient.connect(server.host, port)
                val newSession = newConn.authenticate(authContext(server))
                val newShare = newSession.connectShare(shareName) as DiskShare
                client = newClient
                connection = newConn
                session = newSession
                share = newShare
                return newShare
            }

            private fun openHandle() = synchronized(lock) {
                val activeShare = ensureShareLocked()
                activeShare.openFile(
                    remotePath,
                    EnumSet.of(AccessMask.GENERIC_READ),
                    EnumSet.of(FileAttributes.FILE_ATTRIBUTE_NORMAL),
                    shareAccess,
                    SMB2CreateDisposition.FILE_OPEN,
                    EnumSet.of(SMB2CreateOptions.FILE_RANDOM_ACCESS)
                )
            }

            override fun openRange(startOffset: Long, lengthToRead: Long): CloseableByteReader {
                val smbFile = try {
                    openHandle()
                } catch (_: Throwable) {
                    synchronized(lock) { resetConnectionLocked() }
                    openHandle()
                }

                return object : CloseableByteReader {
                    private var cursor = startOffset.coerceAtLeast(0L)

                    override fun read(buffer: ByteArray, offset: Int, count: Int): Int {
                        val bytesRead = smbFile.read(buffer, cursor, offset, count)
                        if (bytesRead > 0) cursor += bytesRead
                        return bytesRead
                    }

                    override fun close() {
                        runCatching { smbFile.close() }
                    }
                }
            }

            override fun close() {
                synchronized(lock) { resetConnectionLocked() }
            }
        }
    }
}
