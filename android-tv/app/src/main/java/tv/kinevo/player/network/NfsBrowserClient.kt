package tv.kinevo.player.network

import com.emc.ecs.nfsclient.nfs.io.Nfs3File
import com.emc.ecs.nfsclient.nfs.io.NfsFileInputStream
import com.emc.ecs.nfsclient.nfs.nfs3.Nfs3
import com.emc.ecs.nfsclient.rpc.CredentialUnix

/**
 * Explorador y lector NFSv3 directo basado en com.emc.ecs:nfs-client (RFC 1813).
 * Usa NfsFileInputStream(file, offset, bufferSize) para acceso aleatorio real
 * sin recorrer el archivo desde el byte 0.
 */
object NfsBrowserClient {

    private const val STREAM_BUFFER_BYTES = 256 * 1024

    private fun connect(server: NetworkServer): Nfs3 {
        val export = if (server.sharePath.startsWith("/")) server.sharePath else "/${server.sharePath}"
        val credential = CredentialUnix(0, 0, null)
        return Nfs3(server.host, export, credential, 3)
    }

    private fun normalizePath(relativePath: String): String {
        val trimmed = relativePath.trim().replace('\\', '/')
        return if (trimmed.isEmpty() || trimmed == "/") "/" else if (trimmed.startsWith("/")) trimmed else "/$trimmed"
    }

    fun listDirectory(server: NetworkServer, relativePath: String): List<BrowserEntry> {
        val nfs = connect(server)
        val dir = Nfs3File(nfs, normalizePath(relativePath))
        val children = dir.listFiles().orEmpty()
        return children.mapNotNull { file ->
            val name = file.name
            if (name == "." || name == "..") return@mapNotNull null
            val isDir = file.isDirectory
            val isVid = !isDir && MediaFormats.isVideo(name)
            val isSub = !isDir && MediaFormats.isSubtitle(name)
            val isSidecar = !isDir && MediaFormats.isMetadataSidecar(name)
            if (!isDir && !isVid && !isSub && !isSidecar) return@mapNotNull null
            val base = normalizePath(relativePath).trimEnd('/')
            val childPath = if (base.isEmpty()) "/$name" else "$base/$name"
            BrowserEntry(
                name = name,
                path = childPath,
                isDirectory = isDir,
                sizeBytes = if (isDir) 0L else runCatching { file.length() }.getOrDefault(0L),
                isVideo = isVid,
                isSubtitle = isSub,
                isMetadataSidecar = isSidecar
            )
        }.sortedWith(compareBy({ !it.isDirectory }, { it.name.lowercase() }))
    }

    fun createStreamSource(server: NetworkServer, entry: BrowserEntry): RangeStreamSource {
        val path = normalizePath(entry.path)
        return object : RangeStreamSource {
            private val lock = Any()
            @Volatile
            private var cachedNfs: Nfs3? = null
            @Volatile
            private var cachedLength: Long = entry.sizeBytes

            override val fileName: String = entry.name
            override val contentType: String = MediaFormats.mimeFor(entry.name)
            override val length: Long
                get() {
                    if (cachedLength <= 0L) {
                        runCatching {
                            val nfs = ensureConnected()
                            val len = Nfs3File(nfs, path).length()
                            if (len > 0L) cachedLength = len
                        }
                    }
                    return cachedLength
                }

            private fun ensureConnected(): Nfs3 {
                cachedNfs?.let { return it }
                return synchronized(lock) {
                    cachedNfs ?: connect(server).also { cachedNfs = it }
                }
            }

            override fun openRange(startOffset: Long, lengthToRead: Long): CloseableByteReader {
                val safeOffset = startOffset.coerceAtLeast(0L)
                val input = try {
                    val nfs = ensureConnected()
                    NfsFileInputStream(Nfs3File(nfs, path), safeOffset, STREAM_BUFFER_BYTES)
                } catch (_: Throwable) {
                    // Un único reintento con conexión fresca por si el servidor cerró el socket
                    synchronized(lock) { cachedNfs = null }
                    val nfs = ensureConnected()
                    NfsFileInputStream(Nfs3File(nfs, path), safeOffset, STREAM_BUFFER_BYTES)
                }
                return object : CloseableByteReader {
                    override fun read(buffer: ByteArray, offset: Int, count: Int): Int {
                        return input.read(buffer, offset, count)
                    }

                    override fun close() {
                        runCatching { input.close() }
                    }
                }
            }

            override fun close() {
                synchronized(lock) { cachedNfs = null }
            }
        }
    }
}
