package tv.kinevo.player.network

import java.io.BufferedOutputStream
import java.io.Closeable
import java.io.IOException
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
interface RangeStreamSource : Closeable {
    val fileName: String
    val contentType: String
    val length: Long
    fun openRange(startOffset: Long, lengthToRead: Long): CloseableByteReader
    override fun close() {}
}

interface CloseableByteReader : Closeable {
    fun read(buffer: ByteArray, offset: Int, count: Int): Int
}

/**
 * Excepción controlada para errores recuperables de red o bloqueos temporales en el origen.
 * Permite que el proxy responda 503 Service Unavailable en lugar de truncar un 206 activo.
 */
open class StreamUnavailableException(
    override val message: String,
    cause: Throwable? = null
) : RuntimeException(message, cause)

/**
 * Proxy HTTP/1.1 ligero escuchando exclusivamente en 127.0.0.1.
 * Soporta HEAD, GET, Range: bytes=start-end (206 Partial Content) y flujo de
 * longitud desconocida. Abre y valida el primer bloque antes de enviar cabeceras
 * HTTP para evitar congelar libmpv si el NAS devuelve un bloqueo temporal.
 */
object LocalRangeProxy {

    private const val CHUNK_BYTES = 128 * 1024 // 128 KB por bloque (ágil en saltos y ligero en 2 GB RAM)

    private val sources = ConcurrentHashMap<String, RangeStreamSource>()
    private val executor = Executors.newCachedThreadPool()

    @Volatile
    private var serverSocket: ServerSocket? = null

    @Volatile
    private var port: Int = 0

    @Volatile
    var lastError: String? = null

    @Synchronized
    fun ensureStarted(): Int {
        if (serverSocket != null && serverSocket?.isClosed == false && port > 0) return port
        val socket = ServerSocket(0, 32, InetAddress.getByName("127.0.0.1"))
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
        val existing = sources.values.toList()
        sources.clear()
        lastError = null
        if (existing.isNotEmpty()) {
            executor.execute {
                existing.forEach { src -> runCatching { src.close() } }
            }
        }
    }

    fun unregisterByPrefix(tokens: Collection<String>) {
        tokens.forEach { token ->
            val removed = sources.remove(token)
            if (removed != null) {
                executor.execute { runCatching { removed.close() } }
            }
        }
    }

    private fun acceptLoop(server: ServerSocket) {
        while (!server.isClosed) {
            val client = runCatching { server.accept() }.getOrNull() ?: break
            executor.execute { handleClient(client) }
        }
    }

    private fun handleClient(socket: Socket) {
        socket.use { sock ->
            var headersSent = false
            try {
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
                val hasKnownLength = totalLen > 0L
                val rangeHeader = lines
                    .firstOrNull { it.startsWith("Range:", ignoreCase = true) }
                    ?.substringAfter(":")
                    ?.trim()

                var start = 0L
                var end = if (hasKnownLength) totalLen - 1L else -1L
                var isPartial = false

                if (!rangeHeader.isNullOrBlank() && rangeHeader.startsWith("bytes=") && hasKnownLength) {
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

                val contentLength = if (hasKnownLength) (end - start + 1L) else -1L

                if (method == "HEAD") {
                    sendStreamHeaders(
                        BufferedOutputStream(sock.getOutputStream(), 8 * 1024),
                        source.contentType,
                        isPartial,
                        hasKnownLength,
                        start,
                        end,
                        totalLen,
                        contentLength
                    )
                    headersSent = true
                    return
                }

                source.openRange(start, contentLength).use { reader ->
                    val buffer = ByteArray(CHUNK_BYTES)
                    var remaining = contentLength

                    // Validar apertura y primer bloque ANTES de enviar cabeceras HTTP
                    val firstWant = if (hasKnownLength) {
                        minOf(buffer.size.toLong(), remaining).toInt()
                    } else {
                        buffer.size
                    }
                    val firstRead = if (!hasKnownLength || remaining > 0L) {
                        reader.read(buffer, 0, firstWant)
                    } else {
                        0
                    }

                    // Lectura válida: limpiar cualquier error previo para que no quede congelado en pantalla
                    lastError = null

                    val out = BufferedOutputStream(sock.getOutputStream(), 64 * 1024)
                    sendStreamHeaders(
                        out,
                        source.contentType,
                        isPartial,
                        hasKnownLength,
                        start,
                        end,
                        totalLen,
                        contentLength
                    )
                    headersSent = true

                    if (firstRead > 0) {
                        out.write(buffer, 0, firstRead)
                        if (hasKnownLength) remaining -= firstRead
                    }

                    if (firstRead >= 0) {
                        while (!hasKnownLength || remaining > 0L) {
                            val want = if (hasKnownLength) {
                                minOf(buffer.size.toLong(), remaining).toInt()
                            } else {
                                buffer.size
                            }
                            val read = reader.read(buffer, 0, want)
                            if (read <= 0) break
                            out.write(buffer, 0, read)
                            if (hasKnownLength) remaining -= read
                        }
                    }
                    out.flush()
                }
            } catch (_: IOException) {
                // Es normal que libmpv cierre una conexión de sonda al buscar en un MKV
            } catch (err: StreamUnavailableException) {
                lastError = err.message
                if (!headersSent) {
                    runCatching { sendSimple(sock, "503 Service Unavailable", retryAfterSeconds = 1) }
                }
            } catch (err: Throwable) {
                val msg = err.message ?: err.javaClass.simpleName
                lastError = if (msg.startsWith("El NAS")) msg else "Proxy red: $msg"
                if (!headersSent) {
                    runCatching { sendSimple(sock, "503 Service Unavailable", retryAfterSeconds = 1) }
                }
            }
        }
    }

    private fun sendStreamHeaders(
        out: BufferedOutputStream,
        contentType: String,
        isPartial: Boolean,
        hasKnownLength: Boolean,
        start: Long,
        end: Long,
        totalLen: Long,
        contentLength: Long
    ) {
        val status = if (isPartial) "206 Partial Content" else "200 OK"
        val headerBuilder = StringBuilder()
            .append("HTTP/1.1 ").append(status).append("\r\n")
            .append("Content-Type: ").append(contentType).append("\r\n")
            .append("Accept-Ranges: ").append(if (hasKnownLength) "bytes" else "none").append("\r\n")
            .append("Connection: close\r\n")
        if (hasKnownLength) {
            headerBuilder.append("Content-Length: ").append(contentLength).append("\r\n")
        }
        if (isPartial && hasKnownLength) {
            headerBuilder
                .append("Content-Range: bytes ")
                .append(start).append("-").append(end)
                .append("/").append(totalLen).append("\r\n")
        }
        headerBuilder.append("\r\n")
        out.write(headerBuilder.toString().toByteArray(Charsets.US_ASCII))
        out.flush()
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

    private fun sendSimple(socket: Socket, status: String, retryAfterSeconds: Int? = null) {
        val extra = if (retryAfterSeconds != null) "Retry-After: $retryAfterSeconds\r\n" else ""
        val resp = "HTTP/1.1 $status\r\n${extra}Content-Length: 0\r\nConnection: close\r\n\r\n"
        socket.getOutputStream().write(resp.toByteArray(Charsets.US_ASCII))
        socket.getOutputStream().flush()
    }
}
