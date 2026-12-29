package tv.kinevo.player.network

import com.hierynomus.msdtyp.AccessMask
import com.hierynomus.msfscc.FileAttributes
import com.hierynomus.mssmb2.SMB2CreateDisposition
import com.hierynomus.mssmb2.SMB2CreateOptions
import com.hierynomus.mssmb2.SMB2ShareAccess
import com.hierynomus.mssmb2.SMBApiException
import com.hierynomus.smbj.SMBClient
import com.hierynomus.smbj.SmbConfig
import com.hierynomus.smbj.auth.AuthenticationContext
import com.hierynomus.smbj.common.SMBRuntimeException
import com.hierynomus.smbj.connection.Connection
import com.hierynomus.smbj.session.Session
import com.hierynomus.smbj.share.DiskShare
import com.hierynomus.smbj.share.File as SmbFile
import java.io.IOException
import java.util.EnumSet
import java.util.concurrent.TimeUnit

/**
 * Explorador y lector SMBv2/SMBv3 directo basado en smbj.
 * Mantiene un único manejador de solo lectura por vídeo y serializa cada lectura
 * posicional para evitar bloqueos STATUS_FILE_LOCK_CONFLICT (0xc0000054) en NAS Samba
 * al adelantar o retroceder rápidamente.
 */
object SmbBrowserClient {

    private const val MAX_SMB_READ_BYTES = 128 * 1024
    private val RETRY_DELAYS_MS = longArrayOf(120L, 250L, 500L, 900L)

    // Códigos NTSTATUS estándar (MS-ERREF) comparados en 32 bits sin signo
    private const val STATUS_INVALID_HANDLE = 0xC0000008L
    private const val STATUS_END_OF_FILE = 0xC0000011L
    private const val STATUS_SHARING_VIOLATION = 0xC0000043L
    private const val STATUS_FILE_LOCK_CONFLICT = 0xC0000054L
    private const val STATUS_NETWORK_NAME_DELETED = 0xC00000C9L
    private const val STATUS_FILE_CLOSED = 0xC0000128L
    private const val STATUS_USER_SESSION_DELETED = 0xC0000203L
    private const val STATUS_CONNECTION_DISCONNECTED = 0xC000020CL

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

    private fun normalizedStatus(err: SMBApiException): Long =
        err.statusCode and 0xFFFFFFFFL

    private fun isLockConflict(status: Long): Boolean =
        status == STATUS_FILE_LOCK_CONFLICT || status == STATUS_SHARING_VIOLATION

    private fun isSessionOrHandleLost(status: Long): Boolean =
        status == STATUS_INVALID_HANDLE ||
            status == STATUS_FILE_CLOSED ||
            status == STATUS_NETWORK_NAME_DELETED ||
            status == STATUS_USER_SESSION_DELETED ||
            status == STATUS_CONNECTION_DISCONNECTED

    private fun formatLockMessage(status: Long): String {
        val hex = "0x" + status.toString(16).padStart(8, '0')
        return "El NAS tiene este archivo bloqueado temporalmente (SMB $hex). Cierra descargas o accesos simultáneos e inténtalo de nuevo."
    }

    private fun sleepQuietly(ms: Long) {
        runCatching { Thread.sleep(ms) }
    }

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
                        val isSidecar = !isDir && MediaFormats.isMetadataSidecar(name)
                        if (!isDir && !isVid && !isSub && !isSidecar) return@mapNotNull null
                        val childPath = if (cleanDir.isEmpty()) name else "$cleanDir\\$name"
                        BrowserEntry(
                            name = name,
                            path = childPath,
                            isDirectory = isDir,
                            sizeBytes = if (isDir) 0L else info.endOfFile,
                            isVideo = isVid,
                            isSubtitle = isSub,
                            isMetadataSidecar = isSidecar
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
        val createOptions = EnumSet.of(
            SMB2CreateOptions.FILE_RANDOM_ACCESS,
            SMB2CreateOptions.FILE_NON_DIRECTORY_FILE
        )

        return object : RangeStreamSource {
            private val sessionLock = Any()
            private var closed = false
            private var client: SMBClient? = null
            private var connection: Connection? = null
            private var session: Session? = null
            private var share: DiskShare? = null
            private var sharedFile: SmbFile? = null

            override val fileName: String = entry.name
            override val contentType: String = MediaFormats.mimeFor(entry.name)
            override val length: Long = entry.sizeBytes

            private fun resetFileLocked() {
                runCatching { sharedFile?.close() }
                sharedFile = null
            }

            private fun resetConnectionLocked() {
                resetFileLocked()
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

            private fun ensureFileLocked(): SmbFile {
                if (closed) throw IOException("Sesión SMB cerrada")
                val existingFile = sharedFile
                val existingShare = share
                if (existingFile != null && existingShare != null && existingShare.isConnected) {
                    return existingFile
                }
                resetFileLocked()
                val activeShare = ensureShareLocked()
                val opened = activeShare.openFile(
                    remotePath,
                    EnumSet.of(AccessMask.FILE_READ_DATA),
                    null,
                    shareAccess,
                    SMB2CreateDisposition.FILE_OPEN,
                    createOptions
                )
                sharedFile = opened
                return opened
            }

            private fun ensureFileWithRetry() {
                var lastErr: Throwable? = null
                for (attempt in 0..RETRY_DELAYS_MS.size) {
                    try {
                        synchronized(sessionLock) {
                            ensureFileLocked()
                        }
                        return
                    } catch (err: SMBApiException) {
                        lastErr = err
                        val status = normalizedStatus(err)
                        if (isLockConflict(status)) {
                            synchronized(sessionLock) {
                                if (attempt >= 2) resetConnectionLocked() else resetFileLocked()
                            }
                            if (attempt < RETRY_DELAYS_MS.size) {
                                sleepQuietly(RETRY_DELAYS_MS[attempt])
                                continue
                            }
                            throw StreamUnavailableException(formatLockMessage(status), err)
                        }
                        if (isSessionOrHandleLost(status)) {
                            synchronized(sessionLock) { resetConnectionLocked() }
                            if (attempt < RETRY_DELAYS_MS.size) {
                                sleepQuietly(RETRY_DELAYS_MS[attempt])
                                continue
                            }
                        }
                        throw err
                    } catch (err: Throwable) {
                        lastErr = err
                        if (err is IOException || err is SMBRuntimeException) {
                            synchronized(sessionLock) { resetConnectionLocked() }
                            if (attempt < RETRY_DELAYS_MS.size) {
                                sleepQuietly(RETRY_DELAYS_MS[attempt])
                                continue
                            }
                        }
                        throw err
                    }
                }
                throw StreamUnavailableException(
                    "No se pudo abrir el archivo en el NAS (${lastErr?.message ?: "error SMB"}).",
                    lastErr
                )
            }

            private fun readChunkWithRetry(buffer: ByteArray, fileOffset: Long, bufferOffset: Int, count: Int): Int {
                if (length > 0L && fileOffset >= length) return -1
                val boundedCount = minOf(count, MAX_SMB_READ_BYTES)
                var lastErr: Throwable? = null

                for (attempt in 0..RETRY_DELAYS_MS.size) {
                    try {
                        return synchronized(sessionLock) {
                            val file = ensureFileLocked()
                            file.read(buffer, fileOffset, bufferOffset, boundedCount)
                        }
                    } catch (err: SMBApiException) {
                        lastErr = err
                        val status = normalizedStatus(err)
                        if (status == STATUS_END_OF_FILE) {
                            return -1
                        }
                        if (isLockConflict(status)) {
                            synchronized(sessionLock) {
                                if (attempt >= 2) {
                                    resetConnectionLocked()
                                } else if (attempt >= 1) {
                                    resetFileLocked()
                                }
                            }
                            if (attempt < RETRY_DELAYS_MS.size) {
                                sleepQuietly(RETRY_DELAYS_MS[attempt])
                                continue
                            }
                            throw StreamUnavailableException(formatLockMessage(status), err)
                        }
                        if (isSessionOrHandleLost(status)) {
                            synchronized(sessionLock) { resetConnectionLocked() }
                            if (attempt < RETRY_DELAYS_MS.size) {
                                sleepQuietly(RETRY_DELAYS_MS[attempt])
                                continue
                            }
                            throw StreamUnavailableException(
                                "La conexión con el NAS se interrumpió momentáneamente. Reintentando…",
                                err
                            )
                        }
                        throw err
                    } catch (err: Throwable) {
                        lastErr = err
                        if (err is IOException || err is SMBRuntimeException) {
                            synchronized(sessionLock) { resetConnectionLocked() }
                            if (attempt < RETRY_DELAYS_MS.size) {
                                sleepQuietly(RETRY_DELAYS_MS[attempt])
                                continue
                            }
                        }
                        throw err
                    }
                }
                throw StreamUnavailableException(
                    "Error leyendo el vídeo desde el NAS (${lastErr?.message ?: "error SMB"}).",
                    lastErr
                )
            }

            override fun openRange(startOffset: Long, lengthToRead: Long): CloseableByteReader {
                ensureFileWithRetry()
                return object : CloseableByteReader {
                    private var cursor = startOffset.coerceAtLeast(0L)

                    override fun read(buffer: ByteArray, offset: Int, count: Int): Int {
                        val bytesRead = readChunkWithRetry(buffer, cursor, offset, count)
                        if (bytesRead > 0) cursor += bytesRead
                        return bytesRead
                    }

                    override fun close() {
                        // El manejador único se comparte entre sondas de salto y se libera en RangeStreamSource.close()
                    }
                }
            }

            override fun close() {
                synchronized(sessionLock) {
                    closed = true
                    resetConnectionLocked()
                }
            }
        }
    }
}
