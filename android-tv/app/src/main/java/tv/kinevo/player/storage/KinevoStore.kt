package tv.kinevo.player.storage

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import tv.kinevo.player.network.NetworkServer
import tv.kinevo.player.network.PlaybackProgress
import tv.kinevo.player.network.SourceProtocol

/**
 * Almacén local en el televisor (SharedPreferences):
 * - Servidores SMB / NFS favoritos (credenciales nunca salen del TV)
 * - Última carpeta abierta por cada fuente
 * - Último minuto reproducido por cada vídeo
 */
class KinevoStore(context: Context) {

    private val prefs = context.getSharedPreferences("kinevo_tv_store", Context.MODE_PRIVATE)

    fun loadServers(): List<NetworkServer> {
        val raw = prefs.getString(KEY_SERVERS, null) ?: return emptyList()
        return runCatching {
            val array = JSONArray(raw)
            List(array.length()) { index ->
                val obj = array.getJSONObject(index)
                NetworkServer(
                    id = obj.getString("id"),
                    name = obj.getString("name"),
                    protocol = SourceProtocol.valueOf(obj.getString("protocol")),
                    host = obj.getString("host"),
                    sharePath = obj.getString("sharePath"),
                    port = obj.optInt("port", 445),
                    username = obj.optString("username", ""),
                    password = obj.optString("password", ""),
                    domain = obj.optString("domain", "")
                )
            }
        }.getOrDefault(emptyList())
    }

    fun saveServers(servers: List<NetworkServer>) {
        val array = JSONArray()
        servers.forEach { server ->
            val obj = JSONObject()
                .put("id", server.id)
                .put("name", server.name)
                .put("protocol", server.protocol.name)
                .put("host", server.host)
                .put("sharePath", server.sharePath)
                .put("port", server.port)
                .put("username", server.username)
                .put("password", server.password)
                .put("domain", server.domain)
            array.put(obj)
        }
        prefs.edit().putString(KEY_SERVERS, array.toString()).apply()
    }

    fun upsertServer(server: NetworkServer): List<NetworkServer> {
        val current = loadServers().filterNot { it.id == server.id }.toMutableList()
        current.add(0, server)
        saveServers(current)
        return current
    }

    fun deleteServer(serverId: String): List<NetworkServer> {
        val next = loadServers().filterNot { it.id == serverId }
        saveServers(next)
        prefs.edit().remove("last_path_$serverId").apply()
        return next
    }

    fun getLastPath(sourceId: String, defaultPath: String): String =
        prefs.getString("last_path_$sourceId", defaultPath) ?: defaultPath

    fun saveLastPath(sourceId: String, path: String) {
        prefs.edit().putString("last_path_$sourceId", path).apply()
    }

    fun getProgress(key: String): PlaybackProgress? {
        val raw = prefs.getString("prog_$key", null) ?: return null
        return runCatching {
            val obj = JSONObject(raw)
            val pos = obj.getDouble("pos")
            val dur = obj.getDouble("dur")
            if (pos < 8.0) return null
            if (dur > 0.0 && pos / dur > 0.95) return null
            PlaybackProgress(
                key = key,
                positionSec = pos,
                durationSec = dur,
                updatedAt = obj.optLong("at", 0L)
            )
        }.getOrNull()
    }

    fun saveProgress(key: String, positionSec: Double, durationSec: Double) {
        if (!positionSec.isFinite() || positionSec < 5.0) return
        if (durationSec > 0.0 && positionSec / durationSec > 0.95) {
            prefs.edit().remove("prog_$key").apply()
            return
        }
        val obj = JSONObject()
            .put("pos", positionSec)
            .put("dur", durationSec)
            .put("at", System.currentTimeMillis())
        prefs.edit().putString("prog_$key", obj.toString()).apply()
    }

    fun isVideoOnlyFilter(): Boolean = prefs.getBoolean(KEY_VIDEO_ONLY, false)

    fun setVideoOnlyFilter(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_VIDEO_ONLY, enabled).apply()
    }

    fun isListViewMode(): Boolean = prefs.getBoolean(KEY_LIST_VIEW, false)

    fun setListViewMode(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_LIST_VIEW, enabled).apply()
    }

    fun isAutoFetchMetadata(): Boolean = prefs.getBoolean(KEY_AUTO_FETCH_META, true)

    fun setAutoFetchMetadata(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_AUTO_FETCH_META, enabled).apply()
    }

    fun getTmdbApiKey(): String =
        (prefs.getString(KEY_TMDB_API, "") ?: "").replace(Regex("\\s+"), "").trim()

    fun setTmdbApiKey(apiKey: String) {
        prefs.edit().putString(KEY_TMDB_API, apiKey.replace(Regex("\\s+"), "").trim()).apply()
    }

    companion object {
        private const val KEY_SERVERS = "favorite_servers_json"
        private const val KEY_VIDEO_ONLY = "browser_video_only"
        private const val KEY_LIST_VIEW = "browser_list_view"
        private const val KEY_AUTO_FETCH_META = "meta_auto_fetch"
        private const val KEY_TMDB_API = "meta_tmdb_api_key"
    }
}
