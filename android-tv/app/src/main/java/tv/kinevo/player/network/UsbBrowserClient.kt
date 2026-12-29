package tv.kinevo.player.network

import android.content.Context
import android.os.Build
import android.os.Environment
import android.os.storage.StorageManager
import java.io.File

data class UsbVolume(
    val id: String,
    val label: String,
    val path: String
)

/**
 * Detección y lectura directa de discos USB / almacenamiento local en Android TV 11 (/storage/)
 * sin abrir el selector externo de Google ni copiar archivos.
 */
object UsbBrowserClient {

    fun hasAllFilesAccess(): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Environment.isExternalStorageManager()
        } else {
            true
        }

    fun listVolumes(context: Context): List<UsbVolume> {
        val found = linkedMapOf<String, UsbVolume>()

        // 1. StorageManager oficial de Android TV
        runCatching {
            val sm = context.getSystemService(Context.STORAGE_SERVICE) as? StorageManager
            sm?.storageVolumes?.forEach { vol ->
                val dir = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    vol.directory
                } else {
                    null
                }
                if (dir != null && dir.exists() && dir.canRead()) {
                    val label = if (vol.isPrimary) "Almacenamiento TV" else (vol.getDescription(context) ?: dir.name)
                    found[dir.absolutePath] = UsbVolume(
                        id = "usb-${dir.absolutePath.hashCode()}",
                        label = label,
                        path = dir.absolutePath
                    )
                }
            }
        }

        // 2. Escaneo directo de /storage y /mnt/media_rw (TCL C725 monta discos USB ahí)
        listOf("/storage", "/mnt/media_rw").forEach { rootPath ->
            val root = File(rootPath)
            if (root.exists() && root.isDirectory) {
                root.listFiles()?.forEach { child ->
                    val name = child.name
                    if (child.isDirectory && name != "self" && name != "emulated" && child.canRead()) {
                        found.putIfAbsent(
                            child.absolutePath,
                            UsbVolume(
                                id = "usb-${child.absolutePath.hashCode()}",
                                label = "USB · $name",
                                path = child.absolutePath
                            )
                        )
                    }
                }
            }
        }

        // 3. Respaldo: almacenamiento interno del TV
        val internal = Environment.getExternalStorageDirectory()
        if (internal.exists()) {
            found.putIfAbsent(
                internal.absolutePath,
                UsbVolume(
                    id = "usb-internal",
                    label = "Almacenamiento TV",
                    path = internal.absolutePath
                )
            )
        }

        return found.values.sortedBy { it.label.startsWith("Almacenamiento") }
    }

    fun listDirectory(path: String): List<BrowserEntry> {
        val dir = File(path)
        if (!dir.exists() || !dir.isDirectory) return emptyList()
        val children = dir.listFiles() ?: return emptyList()
        return children.mapNotNull { file ->
            if (file.name.startsWith(".")) return@mapNotNull null
            val isDir = file.isDirectory
            val isVid = !isDir && MediaFormats.isVideo(file.name)
            val isSub = !isDir && MediaFormats.isSubtitle(file.name)
            val isSidecar = !isDir && MediaFormats.isMetadataSidecar(file.name)
            if (!isDir && !isVid && !isSub && !isSidecar) return@mapNotNull null
            BrowserEntry(
                name = file.name,
                path = file.absolutePath,
                isDirectory = isDir,
                sizeBytes = if (isDir) 0L else file.length(),
                isVideo = isVid,
                isSubtitle = isSub,
                isMetadataSidecar = isSidecar
            )
        }.sortedWith(compareBy({ !it.isDirectory }, { it.name.lowercase() }))
    }
}
