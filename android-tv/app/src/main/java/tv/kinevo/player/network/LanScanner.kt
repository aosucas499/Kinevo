package tv.kinevo.player.network

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import java.net.Inet4Address
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.Socket

/**
 * Escáner rápido de red local (/24) para encontrar equipos con SMB (445) o NFSv3 (2049).
 */
object LanScanner {

    private fun localSubnetPrefix(): String? {
        runCatching {
            val interfaces = NetworkInterface.getNetworkInterfaces() ?: return null
            for (iface in interfaces) {
                if (!iface.isUp || iface.isLoopback) continue
                for (addr in iface.inetAddresses) {
                    if (addr is Inet4Address && addr.isSiteLocalAddress) {
                        val ip = addr.hostAddress ?: continue
                        val parts = ip.split(".")
                        if (parts.size == 4) return "${parts[0]}.${parts[1]}.${parts[2]}"
                    }
                }
            }
        }
        return null
    }

    private fun isPortOpen(ip: String, port: Int, timeoutMs: Int = 220): Boolean = runCatching {
        Socket().use { socket ->
            socket.connect(InetSocketAddress(ip, port), timeoutMs)
            true
        }
    }.getOrDefault(false)

    suspend fun scan(): List<DiscoveredHost> = coroutineScope {
        val prefix = localSubnetPrefix() ?: return@coroutineScope emptyList()
        (1..254).chunked(32).flatMap { batch ->
            batch.map { host ->
                async(Dispatchers.IO) {
                    val ip = "$prefix.$host"
                    val smb = isPortOpen(ip, 445)
                    val nfs = isPortOpen(ip, 2049)
                    if (smb || nfs) DiscoveredHost(ip, smb, nfs) else null
                }
            }.awaitAll().filterNotNull()
        }
    }
}
