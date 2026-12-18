package tv.kinevo.player.network

import java.io.BufferedOutputStream
import java.io.Closeable
import java.io.InputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors

/**
 * Fuente remota legible por rangos de bytes (sin copiar el archivo completo al disco).
 */
interface RangeStreamSource {
    val fileName: String
    val contentType: String
    val length: Long
    fun openRange(startOffset: Long, lengthToRead: Long): CloseableByteReader
}

interface CloseableByteReader : Closeable {
    fun read(buffer: ByteArray, offset: Int, count: Int): Int
}

/**
 * Proxy HTTP/1.1 ligero escuchando exclusivamente en 127.0.0.1.
 * Soporta HEAD, GET y Range: bytes=start-end (206 Partial Content) para que
 * libmpv pueda rebobinar y avanzar instantáneamente sobre SMB o NFS sin copiar nada.
 */
object LocalRangeProxy {

    private const val CHUNK_BYTES = 512 * 1024 // 512 KB por bloque (suave en 2 GB RAM)

    private val sources = ConcurrentHashMap<String, RangeStreamSource>()
    private val executor = Executors.newCachedThreadPool()

    @Volatile
    private var serverSocket: ServerSocket? = null

    @Volatile
    private var port: Int = 0

    @Synchronized
    fun ensureStarted(): Int {
        if (serverSocket != null && serverSocket?.isClosed == false && port > 0) return port
        val socket = ServerSocket(0, 16, InetAddress.getByName("127.0.0.1"))
        serverSocket = socket
        port = socket.localPort
        executor.execute { acceptLoop(socket) }
        return port
    }

    fun register(source: RangeStreamSource): String {
        val localPort = ensureStarted()
        val token = UUID.randomUUID().toString()
        sources[token] = source
        val safeName = source.fileName.replace(Regex("[^A-Za-z0-9._-]"), "_")
        return "http://127.0.0.1:$localPort/stream/$token/$safeName"
    }

    fun clearAll() {
        sources.clear()
    }

    fun unregisterByPrefix(tokens: Collection<String>) {
        tokens.forEach { sources.remove(it) }
    }

    private fun acceptLoop(server: ServerSocket) {
        while (!server.isClosed) {
            val client = runCatching { server.accept() }.getOrNull() ?: break
            executor.execute { handleClient(client) }
        }
    }

    private fun handleClient(socket: Socket) {
        socket.use { sock ->
            runCatching {
                sock.tcpNoDelay = true
                sock.soTimeout = 30_000
                val input = sock.getInputStream()
                val requestHead = readHttpHeaders(input) ?: return
                val lines = requestHead.split("\r\n")
                if (lines.isEmpty()) return

                val reqParts = lines[0].split(" ")
                if (reqParts.size < 2) return
                val method = reqParts[0].uppercase()
                val rawPath = reqParts[1].substringBefore('?')

                val pathSegments = rawPath.split("/").filter { it.isNotBlank() }
                if (pathSegments.size < 2 || pathSegments[0] != "stream") {
                    sendSimple(sock, "404 Not Found")
                    return
                }

                val token = pathSegments[1]
                val source = sources[token] ?: run {
                    sendSimple(sock, "404 Not Found")
                    return
                }

                val totalLen = source.length
                val rangeHeader = lines
                    .firstOrNull { it.startsWith("Range:", ignoreCase = true) }
                    ?.substringAfter(":")
                    ?.trim()

                var start = 0L
                var end = (totalLen - 1L).coerceAtLeast(0L)
                var isPartial = false

                if (!rangeHeader.isNullOrBlank() && rangeHeader.startsWith("bytes=") && totalLen > 0L) {
                    val spec = rangeHeader.removePrefix("bytes=").substringBefore(",").trim()
                    val dash = spec.indexOf('-')
                    if (dash >= 0) {
                        val sStr = spec.substring(0, dash).trim()
                        val eStr = spec.substring(dash + 1).trim()
                        if (sStr.isNotEmpty()) {
                            start = sStr.toLongOrNull() ?: 0L
                            end = if (eStr.isNotEmpty()) eStr.toLongOrNull() ?: (totalLen - 1L) else (totalLen - 1L)
                        } else if (eStr.isNotEmpty()) {
                            val suffix = eStr.toLongOrNull() ?: 0L
                            start = (totalLen - suffix).coerceAtLeast(0L)
                            end = totalLen - 1L
                        }
                        if (end >= totalLen) end = totalLen - 1L
                        if (start < 0L) start = 0L
                        if (start > end) {
                            sendSimple(sock, "416 Range Not Satisfiable")
                            return
                        }
                        isPartial = true
                    }
                }

                val contentLength = if (totalLen <= 0L) 0L else (end - start + 1L)
                val out = BufferedOutputStream(sock.getOutputStream(), 64 * 1024)
                val status = if (isPartial) "206 Partial Content" else "200 OK"
                val headerBuilder = StringBuilder()
                    .append("HTTP/1.1 ").append(status).append("\r\n")
                    .append("Content-Type: ").append(source.contentType).append("\r\n")
                    .append("Accept-Ranges: bytes\r\n")
                    .append("Connection: close\r\n")
                if (totalLen >= 0L) {
                    headerBuilder.append("Content-Length: ").append(contentLength).append("\r\n")
                }
                if (isPartial && totalLen > 0L) {
                    headerBuilder.append("Content-Range: bytes ").append(start).append("-").append(end).append("/").append(totalLen).append("\r\n")
                }
                headerBuilder.append("\r\n")
                out.write(headerBuilder.toString().toByteArray(Charsets.US_ASCII))
                out.flush()

                if (method == "HEAD" || contentLength == 0L) return

                source.openRange(start, contentLength).use { reader ->
                    val buffer = ByteArray(CHUNK_BYTES)
                    var remaining = contentLength
                    while (remaining > 0L) {
                        val want = minOf(buffer.size.toLong(), remaining).toInt()
                        val read = reader.read(buffer, 0, want)
                        if (read <= 0) break
                        out.write(buffer, 0, read)
                        remaining -= read
                    }
                    out.flush()
                }
            }
        }
    }

    private fun readHttpHeaders(input: InputStream): String? {
        val sb = StringBuilder()
        val buf = ByteArray(1)
        while (sb.length < 8192) {
            val r = input.read(buf)
            if (r == -1) break
            sb.append(buf[0].toInt().toChar())
            val len = sb.length
            if (len >= 4 &&
                sb[len - 4] == '\r' &&
                sb[len - 3] == '\n' &&
                sb[len - 2] == '\r' &&
                sb[len - 1] == '\n'
            ) {
                return sb.toString()
            }
        }
        return if (sb.isNotEmpty()) sb.toString() else null
    }

    private fun sendSimple(socket: Socket, status: String) {
        val resp = "HTTP/1.1 $status\r\nContent-Length: 0\r\nConnection: close\r\n\r\n"
        socket.getOutputStream().write(resp.toByteArray(Charsets.US_ASCII))
        socket.getOutputStream().flush()
    }
}
