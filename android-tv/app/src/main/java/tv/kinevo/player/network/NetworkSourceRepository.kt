package tv.kinevo.player.network

enum class SourceProtocol { SMB, NFS, USB, LOCAL }

data class MediaSourceConfig(
    val id: String,
    val name: String,
    val protocol: SourceProtocol,
    val version: String,
    val host: String,
    val sharePath: String,
    val port: Int,
    val username: String
)

object NetworkSourceRepository {
    val defaultSources: List<MediaSourceConfig> = listOf(
        MediaSourceConfig(
            id = "src-nas-nfs",
            name = "NAS Salón — Películas 4K",
            protocol = SourceProtocol.NFS,
            version = "NFSv3",
            host = "192.168.1.40",
            sharePath = "/volume1/cine_uhd",
            port = 2049,
            username = "solo_lectura"
        ),
        MediaSourceConfig(
            id = "src-nas-smb",
            name = "Servidor PC — Series y Anime",
            protocol = SourceProtocol.SMB,
            version = "SMBv3",
            host = "192.168.1.22",
            sharePath = "Media/Series",
            port = 445,
            username = "kinevo_tv"
        ),
        MediaSourceConfig(
            id = "src-usb-main",
            name = "SSD Externo USB",
            protocol = SourceProtocol.USB,
            version = "SAF / exFAT",
            host = "Local",
            sharePath = "/storage/USB-CINE/Peliculas",
            port = 0,
            username = "local"
        )
    )

    fun buildPlaybackUri(source: MediaSourceConfig, relativePath: String): String {
        val cleanPath = relativePath.trimStart('/')
        return when (source.protocol) {
            SourceProtocol.NFS -> "nfs://${source.host}${source.sharePath}/$cleanPath"
            SourceProtocol.SMB -> "smb://${source.host}/${source.sharePath.trimStart('/')}/$cleanPath"
            SourceProtocol.USB -> "${source.sharePath}/$cleanPath"
            SourceProtocol.LOCAL -> cleanPath
        }
    }
}
