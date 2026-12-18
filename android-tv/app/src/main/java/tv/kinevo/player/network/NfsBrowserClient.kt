package tv.kinevo.player.network

import com.emc.ecs.nfsclient.nfs.io.Nfs3File
import com.emc.ecs.nfsclient.nfs.io.NfsFileInputStream
import com.emc.ecs.nfsclient.nfs.nfs3.Nfs3
import com.emc.ecs.nfsclient.rpc.CredentialUnix

/**
 * Explorador y lector NFSv3 directo basado en com.emc.ecs:nfs-client (RFC 1813).
 * Funciona con streaming por bloques sobre el proxy HTTP Range sin copiar archivos.
 */
object NfsBrowserClient {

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
        val children = dir.listFiles() ?: emptyArray()
        return children.mapNotNull { file ->
            val name = file.name
            if (name == "." || name == "..") return@mapNotNull null
            val isDir = file.isDirectory
            val isVid = !isDir && MediaFormats.isVideo(name)
            val isSub = !isDir && MediaFormats.isSubtitle(name)
            if (!isDir && !isVid && !isSub) return@mapNotNull null
            val base = normalizePath(relativePath).trimEnd('/')
            val childPath = if (base.isEmpty()) "/$name" else "$base/$name"
            BrowserEntry(
                name = name,
                path = childPath,
                isDirectory = isDir,
                sizeBytes = if (isDir) 0L else runCatching { file.length() }.getOrDefault(0L),
                isVideo = isVid,
                isSubtitle = isSub
            )
        }.sortedWith(compareBy({ !it.isDirectory }, { it.name.lowercase() }))
    }

    fun createStreamSource(server: NetworkServer, entry: BrowserEntry): RangeStreamSource {
        val path = normalizePath(entry.path)
        return object : RangeStreamSource {
            override val fileName: String = entry.name
            override val contentType: String = MediaFormats.mimeFor(entry.name)
            override val length: Long = entry.sizeBytes

            override fun openRange(startOffset: Long, lengthToRead: Long): CloseableByteReader {
                val nfs = connect(server)
                val remoteFile = Nfs3File(nfs, path)
                val input = NfsFileInputStream(remoteFile)
                var remainingSkip = startOffset
                while (remainingSkip > 0L) {
                    val skipped = input.skip(remainingSkip)
                    if (skipped <= 0L) break
                    remainingSkip -= skipped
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
        }
    }
}
