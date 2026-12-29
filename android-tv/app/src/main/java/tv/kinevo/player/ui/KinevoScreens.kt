package tv.kinevo.player.ui

import android.graphics.Bitmap
import android.view.KeyEvent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.delay
import tv.kinevo.player.metadata.MediaMetadata
import tv.kinevo.player.metadata.MediaTitleParser
import tv.kinevo.player.network.BrowserEntry
import tv.kinevo.player.network.DiscoveredHost
import tv.kinevo.player.network.MediaFormats
import tv.kinevo.player.network.NetworkServer
import tv.kinevo.player.network.PlaybackProgress
import tv.kinevo.player.network.SourceProtocol
import tv.kinevo.player.network.UsbVolume
import java.util.Locale

val OledBg = Color(0xFF050507)
val SurfaceDark = Color(0xFF0E1014)
val SurfaceElevated = Color(0xFF15181E)
val BorderSubtle = Color(0x22FFFFFF)
val AmberCinema = Color(0xFFF59E0B)
val AmberSoft = Color(0x26F59E0B)
val TextMuted = Color(0xFFA1A1AA)

@Composable
fun TvActionButton(
    text: String,
    primary: Boolean = false,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    var focused by remember { mutableStateOf(false) }
    val bg = when {
        primary && focused -> Color(0xFFFBBF24)
        primary -> AmberCinema
        focused -> AmberSoft
        else -> SurfaceElevated
    }
    val fg = if (primary) Color(0xFF09090B) else Color.White
    val border = if (focused) BorderStroke(2.dp, AmberCinema) else BorderStroke(1.dp, BorderSubtle)

    Surface(
        modifier = modifier
            .onFocusChanged { focused = it.isFocused }
            .focusable()
            .clickable { onClick() },
        shape = RoundedCornerShape(8.dp),
        color = bg,
        border = border
    ) {
        Text(
            text = text,
            color = fg,
            fontSize = 14.sp,
            fontWeight = if (primary || focused) FontWeight.SemiBold else FontWeight.Medium,
            modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp),
            maxLines = 1
        )
    }
}

@Composable
fun TvCardRow(
    title: String,
    subtitle: String,
    badge: String = "",
    trailingAction: (@Composable () -> Unit)? = null,
    onClick: () -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .onFocusChanged { focused = it.isFocused }
            .focusable()
            .clickable { onClick() },
        shape = RoundedCornerShape(10.dp),
        color = if (focused) Color(0xFF16181F) else SurfaceDark,
        border = if (focused) BorderStroke(2.dp, AmberCinema) else BorderStroke(1.dp, BorderSubtle)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    color = if (focused) AmberCinema else Color.White,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (subtitle.isNotBlank()) {
                    Spacer(Modifier.height(3.dp))
                    Text(
                        text = subtitle,
                        color = TextMuted,
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            if (badge.isNotBlank()) {
                Spacer(Modifier.width(12.dp))
                Text(
                    text = badge,
                    color = AmberCinema,
                    fontSize = 12.sp,
                    fontFamily = FontFamily.Monospace
                )
            }
            if (trailingAction != null) {
                Spacer(Modifier.width(10.dp))
                trailingAction()
            }
        }
    }
}

@Composable
fun HomeScreen(
    appVersion: String,
    hasStorageAccess: Boolean,
    storageNotice: String? = null,
    usbVolumes: List<UsbVolume>,
    servers: List<NetworkServer>,
    onRequestStorageAccess: () -> Unit,
    onRefreshUsb: () -> Unit,
    onOpenUsb: (UsbVolume) -> Unit,
    onOpenServer: (NetworkServer) -> Unit,
    onDeleteServer: (NetworkServer) -> Unit,
    onScanLan: () -> Unit,
    onAddServer: () -> Unit,
    onOpenSettings: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(OledBg)
            .padding(horizontal = 40.dp, vertical = 28.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column {
                Row(
                    verticalAlignment = Alignment.Bottom,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = "Kinevo",
                        color = AmberCinema,
                        fontSize = 32.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "v$appVersion · Explorador interno",
                        color = TextMuted,
                        fontSize = 13.sp,
                        fontFamily = FontFamily.Monospace,
                        modifier = Modifier.padding(bottom = 5.dp)
                    )
                }
                Text(
                    text = "Lectura directa USB (/storage/) y red SMBv2/v3 · NFSv3 sin copiar archivos",
                    color = TextMuted,
                    fontSize = 13.sp
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                TvActionButton(text = "Ajustes", onClick = onOpenSettings)
                TvActionButton(text = "Escanear red", onClick = onScanLan)
                TvActionButton(text = "+ Añadir servidor", primary = true, onClick = onAddServer)
            }
        }

        if (!hasStorageAccess) {
            Spacer(Modifier.height(18.dp))
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(10.dp),
                color = Color(0xFF1A140A),
                border = BorderStroke(1.dp, AmberCinema)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Permiso necesario para leer discos USB directamente",
                            color = Color.White,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = storageNotice ?: "Activa el acceso a archivos en Android TV para leer /storage/* sin usar exploradores externos.",
                            color = if (storageNotice != null) AmberCinema else TextMuted,
                            fontSize = 12.sp
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    TvActionButton(text = "Conceder permiso", primary = true, onClick = onRequestStorageAccess)
                }
            }
        }

        Spacer(Modifier.height(22.dp))
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            contentPadding = PaddingValues(bottom = 24.dp)
        ) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(bottom = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Discos USB y almacenamiento local",
                        color = Color.White,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    TvActionButton(text = "Actualizar USB", onClick = onRefreshUsb)
                }
            }

            if (usbVolumes.isEmpty()) {
                item {
                    Text(
                        text = "No se detectaron discos USB accesibles. Conecta un pendrive o concede el permiso de almacenamiento.",
                        color = TextMuted,
                        fontSize = 13.sp,
                        modifier = Modifier.padding(vertical = 8.dp)
                    )
                }
            } else {
                items(usbVolumes, key = { it.id }) { vol ->
                    TvCardRow(
                        title = vol.label,
                        subtitle = vol.path,
                        badge = "USB directo",
                        onClick = { onOpenUsb(vol) }
                    )
                }
            }

            item {
                Spacer(Modifier.height(14.dp))
                Text(
                    text = "Servidores SMB y NFS guardados",
                    color = Color.White,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(bottom = 4.dp)
                )
            }

            if (servers.isEmpty()) {
                item {
                    Text(
                        text = "Todavía no hay servidores guardados. Usa 'Escanear red' o '+ Añadir servidor'.",
                        color = TextMuted,
                        fontSize = 13.sp,
                        modifier = Modifier.padding(vertical = 8.dp)
                    )
                }
            } else {
                items(servers, key = { it.id }) { srv ->
                    TvCardRow(
                        title = srv.name,
                        subtitle = "${srv.host} · ${srv.sharePath}" + if (srv.username.isNotBlank()) " · ${srv.username}" else "",
                        badge = if (srv.protocol == SourceProtocol.NFS) "NFSv3" else "SMBv2/v3",
                        trailingAction = {
                            TvActionButton(text = "Eliminar", onClick = { onDeleteServer(srv) })
                        },
                        onClick = { onOpenServer(srv) }
                    )
                }
            }
        }
    }
}

@Composable
fun ScannerScreen(
    scanning: Boolean,
    hosts: List<DiscoveredHost>,
    onRescan: () -> Unit,
    onPickHost: (String, SourceProtocol) -> Unit,
    onBack: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(OledBg)
            .padding(horizontal = 40.dp, vertical = 28.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column {
                Text("Escáner de red local", color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.Bold)
                Text(
                    if (scanning) "Buscando equipos con Samba (445) y NFSv3 (2049)…" else "Encontrados: ${hosts.size} equipos",
                    color = TextMuted,
                    fontSize = 13.sp
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                TvActionButton(text = "Volver", onClick = onBack)
                TvActionButton(text = if (scanning) "Escaneando…" else "Volver a escanear", primary = true, onClick = onRescan)
            }
        }

        Spacer(Modifier.height(20.dp))
        LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (!scanning && hosts.isEmpty()) {
                item {
                    Text(
                        "No se detectaron servidores abiertos en tu subred. Puedes añadir la IP manualmente.",
                        color = TextMuted,
                        fontSize = 14.sp
                    )
                }
            }
            items(hosts, key = { it.ip }) { host ->
                TvCardRow(
                    title = host.ip,
                    subtitle = buildString {
                        if (host.hasSmb) append("Samba (puerto 445)")
                        if (host.hasSmb && host.hasNfs) append(" · ")
                        if (host.hasNfs) append("NFSv3 (puerto 2049)")
                    },
                    trailingAction = {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (host.hasNfs) TvActionButton(text = "Usar NFS", primary = true, onClick = { onPickHost(host.ip, SourceProtocol.NFS) })
                            if (host.hasSmb) TvActionButton(text = "Usar SMB", onClick = { onPickHost(host.ip, SourceProtocol.SMB) })
                        }
                    },
                    onClick = {
                        val proto = if (host.hasNfs) SourceProtocol.NFS else SourceProtocol.SMB
                        onPickHost(host.ip, proto)
                    }
                )
            }
        }
    }
}

@Composable
fun AddServerScreen(
    initialHost: String,
    initialProtocol: SourceProtocol,
    onSave: (NetworkServer) -> Unit,
    onCancel: () -> Unit
) {
    var protocol by remember { mutableStateOf(if (initialProtocol == SourceProtocol.NFS) SourceProtocol.NFS else SourceProtocol.SMB) }
    var name by remember { mutableStateOf(if (initialHost.isNotBlank()) "Servidor $initialHost" else "") }
    var host by remember { mutableStateOf(initialHost) }
    var sharePath by remember { mutableStateOf(if (protocol == SourceProtocol.NFS) "/volume1/media" else "media") }
    var username by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var errorMsg by remember { mutableStateOf("") }

    val fieldColors = OutlinedTextFieldDefaults.colors(
        focusedBorderColor = AmberCinema,
        unfocusedBorderColor = BorderSubtle,
        focusedTextColor = Color.White,
        unfocusedTextColor = Color.White,
        focusedLabelColor = AmberCinema,
        unfocusedLabelColor = TextMuted,
        cursorColor = AmberCinema
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(OledBg)
            .padding(horizontal = 40.dp, vertical = 28.dp)
    ) {
        Text("Añadir servidor favorito", color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.Bold)
        Text("Las credenciales se guardan únicamente en este televisor.", color = TextMuted, fontSize = 13.sp)
        Spacer(Modifier.height(18.dp))

        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            TvActionButton(
                text = "Samba (SMBv2/v3)",
                primary = protocol == SourceProtocol.SMB,
                onClick = {
                    protocol = SourceProtocol.SMB
                    if (sharePath.startsWith("/volume")) sharePath = "media"
                }
            )
            TvActionButton(
                text = "NFSv3 (directo)",
                primary = protocol == SourceProtocol.NFS,
                onClick = {
                    protocol = SourceProtocol.NFS
                    if (!sharePath.startsWith("/")) sharePath = "/volume1/$sharePath"
                }
            )
        }

        Spacer(Modifier.height(16.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp), modifier = Modifier.fillMaxWidth()) {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text("Nombre visible") },
                singleLine = true,
                colors = fieldColors,
                modifier = Modifier.weight(1f)
            )
            OutlinedTextField(
                value = host,
                onValueChange = { host = it },
                label = { Text("IP o nombre de equipo") },
                singleLine = true,
                colors = fieldColors,
                modifier = Modifier.weight(1f)
            )
        }

        Spacer(Modifier.height(12.dp))
        OutlinedTextField(
            value = sharePath,
            onValueChange = { sharePath = it },
            label = { Text(if (protocol == SourceProtocol.NFS) "Ruta exportada (ej. /volume1/cine)" else "Carpeta compartida (ej. Peliculas)") },
            singleLine = true,
            colors = fieldColors,
            modifier = Modifier.fillMaxWidth()
        )

        if (protocol == SourceProtocol.SMB) {
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp), modifier = Modifier.fillMaxWidth()) {
                OutlinedTextField(
                    value = username,
                    onValueChange = { username = it },
                    label = { Text("Usuario (vacío = invitado)") },
                    singleLine = true,
                    colors = fieldColors,
                    modifier = Modifier.weight(1f)
                )
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text("Contraseña") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    colors = fieldColors,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        if (errorMsg.isNotBlank()) {
            Spacer(Modifier.height(10.dp))
            Text(errorMsg, color = Color(0xFFF87171), fontSize = 13.sp)
        }

        Spacer(Modifier.height(22.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            TvActionButton(
                text = "Guardar servidor",
                primary = true,
                onClick = {
                    if (name.isBlank() || host.isBlank() || sharePath.isBlank()) {
                        errorMsg = "Completa nombre, IP y ruta compartida."
                    } else {
                        onSave(
                            NetworkServer(
                                id = "srv-${System.currentTimeMillis()}",
                                name = name.trim(),
                                protocol = protocol,
                                host = host.trim(),
                                sharePath = sharePath.trim(),
                                port = if (protocol == SourceProtocol.NFS) 2049 else 445,
                                username = username.trim(),
                                password = password
                            )
                        )
                    }
                }
            )
            TvActionButton(text = "Cancelar", onClick = onCancel)
        }
    }
}

@Composable
fun SettingsScreen(
    autoFetchMetadata: Boolean,
    initialTmdbKey: String,
    cacheSummary: String,
    tmdbStatus: String,
    tmdbStatusOk: Boolean?,
    tmdbTesting: Boolean,
    onTestTmdbKey: (String) -> Unit,
    onSave: (autoFetch: Boolean, tmdbKey: String) -> Unit,
    onClearCache: () -> Unit,
    onBack: () -> Unit
) {
    var autoFetch by remember { mutableStateOf(autoFetchMetadata) }
    var tmdbKey by remember { mutableStateOf(initialTmdbKey) }
    var savedNotice by remember { mutableStateOf("") }

    val fieldColors = OutlinedTextFieldDefaults.colors(
        focusedBorderColor = AmberCinema,
        unfocusedBorderColor = BorderSubtle,
        focusedTextColor = Color.White,
        unfocusedTextColor = Color.White,
        focusedLabelColor = AmberCinema,
        unfocusedLabelColor = TextMuted,
        cursorColor = AmberCinema
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(OledBg)
            .padding(horizontal = 40.dp, vertical = 28.dp)
    ) {
        Text("Ajustes de catálogo · themoviedb.org", color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.Bold)
        Text(
            "Kinevo obtiene carátulas, año, género en español, puntuación y sinopsis directamente de themoviedb.org (TMDB).",
            color = TextMuted,
            fontSize = 13.sp
        )
        Spacer(Modifier.height(22.dp))

        TvCardRow(
            title = if (autoFetch) "Búsqueda automática en TMDB: Activada" else "Búsqueda automática en TMDB: Desactivada",
            subtitle = "Descarga carátula, año, género y sinopsis y los guarda permanentemente en memoria interna.",
            badge = if (autoFetch) "SÍ" else "NO",
            onClick = { autoFetch = !autoFetch }
        )

        Spacer(Modifier.height(16.dp))
        OutlinedTextField(
            value = tmdbKey,
            onValueChange = { tmdbKey = it },
            label = { Text("API Key v3 o token de lectura v4 de themoviedb.org (solo en este TV)") },
            singleLine = true,
            colors = fieldColors,
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(4.dp))
        Text(
            "Cuenta gratuita en themoviedb.org/settings/api · Se admiten tanto la clave API (v3) como el token Bearer (v4).",
            color = TextMuted,
            fontSize = 12.sp
        )

        if (tmdbStatus.isNotBlank()) {
            Spacer(Modifier.height(8.dp))
            Text(
                text = tmdbStatus,
                color = when (tmdbStatusOk) {
                    true -> Color(0xFF4ADE80)
                    false -> Color(0xFFF87171)
                    null -> AmberCinema
                },
                fontSize = 13.sp
            )
        }

        Spacer(Modifier.height(18.dp))
        TvCardRow(
            title = "Vaciar portadas guardadas",
            subtitle = "$cacheSummary · Almacenamiento permanente interno",
            onClick = {
                onClearCache()
                savedNotice = "Portadas y fichas guardadas eliminadas."
            }
        )

        if (savedNotice.isNotBlank()) {
            Spacer(Modifier.height(12.dp))
            Text(savedNotice, color = AmberCinema, fontSize = 13.sp)
        }

        Spacer(Modifier.height(24.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            TvActionButton(
                text = "Guardar ajustes",
                primary = true,
                onClick = { onSave(autoFetch, tmdbKey.replace(Regex("\\s+"), "").trim()) }
            )
            TvActionButton(
                text = if (tmdbTesting) "Probando…" else "Probar conexión TMDB",
                onClick = { onTestTmdbKey(tmdbKey.replace(Regex("\\s+"), "").trim()) }
            )
            TvActionButton(text = "Volver", onClick = onBack)
        }
    }
}

@Composable
private fun FolderMosaicPreview(
    coverPaths: List<String>,
    posterRevision: Int,
    loadPosterBitmap: (String) -> Bitmap?,
    modifier: Modifier = Modifier,
    compact: Boolean = false
) {
    val bitmaps = remember(coverPaths, posterRevision) {
        coverPaths.mapNotNull { path -> loadPosterBitmap(path) }.take(4)
    }

    Box(
        modifier = modifier.background(
            Brush.verticalGradient(listOf(Color(0xFF161922), Color(0xFF0A0B0E)))
        )
    ) {
        when (bitmaps.size) {
            0 -> Box(
                modifier = Modifier.fillMaxSize().padding(if (compact) 4.dp else 14.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = if (compact) "DIR" else "CARPETA",
                    color = AmberCinema,
                    fontSize = if (compact) 10.sp else 11.sp,
                    fontFamily = FontFamily.Monospace
                )
            }
            1 -> Image(
                bitmap = bitmaps[0].asImageBitmap(),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
            2 -> Row(
                modifier = Modifier.fillMaxSize(),
                horizontalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Image(
                    bitmap = bitmaps[0].asImageBitmap(),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.weight(1f).fillMaxHeight()
                )
                Image(
                    bitmap = bitmaps[1].asImageBitmap(),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.weight(1f).fillMaxHeight()
                )
            }
            else -> Column(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Row(
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Image(
                        bitmap = bitmaps[0].asImageBitmap(),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.weight(1f).fillMaxHeight()
                    )
                    Image(
                        bitmap = bitmaps[1].asImageBitmap(),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.weight(1f).fillMaxHeight()
                    )
                }
                Row(
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Image(
                        bitmap = bitmaps[2].asImageBitmap(),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.weight(1f).fillMaxHeight()
                    )
                    if (bitmaps.size >= 4) {
                        Image(
                            bitmap = bitmaps[3].asImageBitmap(),
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.weight(1f).fillMaxHeight()
                        )
                    } else {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .background(Color(0xFF141720))
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun FolderMosaicCard(
    title: String,
    coverPaths: List<String>,
    posterRevision: Int,
    loadPosterBitmap: (String) -> Bitmap?,
    onFocus: () -> Unit,
    onClick: () -> Unit
) {
    var focused by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .onFocusChanged { state ->
                focused = state.isFocused
                if (state.isFocused) onFocus()
            }
            .focusable()
            .clickable { onClick() }
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(2f / 3f),
            shape = RoundedCornerShape(10.dp),
            color = SurfaceDark,
            border = if (focused) BorderStroke(2.5.dp, AmberCinema) else BorderStroke(1.dp, BorderSubtle)
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                FolderMosaicPreview(
                    coverPaths = coverPaths,
                    posterRevision = posterRevision,
                    loadPosterBitmap = loadPosterBitmap,
                    modifier = Modifier.fillMaxSize()
                )
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .background(
                            Brush.verticalGradient(listOf(Color.Transparent, Color(0xD9050507)))
                        )
                        .padding(horizontal = 10.dp, vertical = 8.dp)
                ) {
                    Text(
                        text = if (coverPaths.isEmpty()) "CARPETA" else "CARPETA · ${coverPaths.size}",
                        color = AmberCinema,
                        fontSize = 10.sp,
                        fontFamily = FontFamily.Monospace
                    )
                }
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = title,
            color = if (focused) AmberCinema else Color.White,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = "Pulsa OK para abrir",
            color = TextMuted,
            fontSize = 11.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun TvCompactFolderRow(
    title: String,
    coverPaths: List<String>,
    posterRevision: Int,
    loadPosterBitmap: (String) -> Bitmap?,
    onFocus: () -> Unit,
    onClick: () -> Unit
) {
    var focused by remember { mutableStateOf(false) }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .onFocusChanged { state ->
                focused = state.isFocused
                if (state.isFocused) onFocus()
            }
            .focusable()
            .clickable { onClick() },
        shape = RoundedCornerShape(10.dp),
        color = if (focused) Color(0xFF16181F) else SurfaceDark,
        border = if (focused) BorderStroke(2.dp, AmberCinema) else BorderStroke(1.dp, BorderSubtle)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            FolderMosaicPreview(
                coverPaths = coverPaths,
                posterRevision = posterRevision,
                loadPosterBitmap = loadPosterBitmap,
                compact = true,
                modifier = Modifier
                    .size(width = 54.dp, height = 81.dp)
                    .clip(RoundedCornerShape(6.dp))
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    color = if (focused) AmberCinema else Color.White,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(3.dp))
                Text(
                    text = if (coverPaths.isEmpty()) "Carpeta · Pulsa OK para abrir" else "Carpeta · ${coverPaths.size} portadas guardadas",
                    color = TextMuted,
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Text(
                text = "ABRIR",
                color = AmberCinema,
                fontSize = 11.sp,
                fontFamily = FontFamily.Monospace
            )
        }
    }
}

@Composable
private fun TvCompactVideoRow(
    title: String,
    infoLine: String,
    overview: String,
    posterBitmap: Bitmap?,
    progressFraction: Float?,
    onFocus: () -> Unit,
    onClick: () -> Unit,
    onLongClick: () -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    var longPressConsumed by remember { mutableStateOf(false) }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .onFocusChanged { state ->
                focused = state.isFocused
                if (state.isFocused) onFocus()
            }
            .onPreviewKeyEvent { keyEvent ->
                val native = keyEvent.nativeKeyEvent
                val isOk = native.keyCode == KeyEvent.KEYCODE_DPAD_CENTER || native.keyCode == KeyEvent.KEYCODE_ENTER
                if (!isOk) return@onPreviewKeyEvent false
                when (native.action) {
                    KeyEvent.ACTION_DOWN -> {
                        if (native.isLongPress || native.repeatCount >= 2) {
                            if (!longPressConsumed) {
                                longPressConsumed = true
                                onLongClick()
                            }
                            true
                        } else {
                            false
                        }
                    }
                    KeyEvent.ACTION_UP -> {
                        if (longPressConsumed) {
                            longPressConsumed = false
                            true
                        } else {
                            false
                        }
                    }
                    else -> false
                }
            }
            .focusable()
            .clickable { onClick() },
        shape = RoundedCornerShape(10.dp),
        color = if (focused) Color(0xFF16181F) else SurfaceDark,
        border = if (focused) BorderStroke(2.dp, AmberCinema) else BorderStroke(1.dp, BorderSubtle)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(width = 54.dp, height = 81.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(
                        Brush.verticalGradient(listOf(Color(0xFF161922), Color(0xFF0A0B0E)))
                    )
            ) {
                if (posterBitmap != null) {
                    Image(
                        bitmap = posterBitmap.asImageBitmap(),
                        contentDescription = title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text(
                            text = "VÍDEO",
                            color = AmberCinema,
                            fontSize = 9.sp,
                            fontFamily = FontFamily.Monospace
                        )
                    }
                }
                if (progressFraction != null && progressFraction > 0f) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .fillMaxWidth()
                            .height(3.dp)
                            .background(Color(0x99000000))
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(progressFraction.coerceIn(0f, 1f))
                                .fillMaxHeight()
                                .background(AmberCinema)
                        )
                    }
                }
            }

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    color = if (focused) AmberCinema else Color.White,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (infoLine.isNotBlank()) {
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = infoLine,
                        color = AmberCinema,
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (overview.isNotBlank()) {
                    Spacer(Modifier.height(3.dp))
                    Text(
                        text = overview,
                        color = TextMuted,
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
private fun TvPosterCard(
    title: String,
    caption: String,
    posterBitmap: Bitmap?,
    progressFraction: Float?,
    onFocus: () -> Unit,
    onClick: () -> Unit,
    onLongClick: () -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    var longPressConsumed by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .onFocusChanged { state ->
                focused = state.isFocused
                if (state.isFocused) onFocus()
            }
            .onPreviewKeyEvent { keyEvent ->
                val native = keyEvent.nativeKeyEvent
                val isOk = native.keyCode == KeyEvent.KEYCODE_DPAD_CENTER || native.keyCode == KeyEvent.KEYCODE_ENTER
                if (!isOk) return@onPreviewKeyEvent false
                when (native.action) {
                    KeyEvent.ACTION_DOWN -> {
                        if (native.isLongPress || native.repeatCount >= 2) {
                            if (!longPressConsumed) {
                                longPressConsumed = true
                                onLongClick()
                            }
                            true
                        } else {
                            false
                        }
                    }
                    KeyEvent.ACTION_UP -> {
                        if (longPressConsumed) {
                            longPressConsumed = false
                            true
                        } else {
                            false
                        }
                    }
                    else -> false
                }
            }
            .focusable()
            .clickable { onClick() }
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(2f / 3f),
            shape = RoundedCornerShape(10.dp),
            color = SurfaceDark,
            border = if (focused) BorderStroke(2.5.dp, AmberCinema) else BorderStroke(1.dp, BorderSubtle)
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                if (posterBitmap != null) {
                    Image(
                        bitmap = posterBitmap.asImageBitmap(),
                        contentDescription = title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.verticalGradient(
                                    listOf(Color(0xFF161922), Color(0xFF0A0B0E))
                                )
                            )
                            .padding(14.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                text = "VÍDEO",
                                color = AmberCinema,
                                fontSize = 11.sp,
                                fontFamily = FontFamily.Monospace
                            )
                            Spacer(Modifier.height(8.dp))
                            Text(
                                text = title,
                                color = Color.White,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                                textAlign = TextAlign.Center,
                                maxLines = 4,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                if (progressFraction != null && progressFraction > 0f) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .fillMaxWidth()
                            .height(4.dp)
                            .background(Color(0x99000000))
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(progressFraction.coerceIn(0f, 1f))
                                .fillMaxHeight()
                                .background(AmberCinema)
                        )
                    }
                }
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = title,
            color = if (focused) AmberCinema else Color.White,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        if (caption.isNotBlank()) {
            Text(
                text = caption,
                color = TextMuted,
                fontSize = 11.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun EditMetadataDialog(
    entry: BrowserEntry,
    currentMeta: MediaMetadata?,
    hasTmdbKey: Boolean,
    candidates: List<MediaMetadata>,
    searching: Boolean,
    searched: Boolean,
    searchError: String?,
    loadRemotePreview: suspend (String) -> Bitmap?,
    onSearch: (String) -> Unit,
    onPickCandidate: (MediaMetadata) -> Unit,
    onResetOverride: () -> Unit,
    onOpenSettings: () -> Unit,
    onDismiss: () -> Unit
) {
    val parsedInitial = remember(entry.path) { MediaTitleParser.parse(entry.name) }
    var query by remember(entry.path) {
        mutableStateOf(currentMeta?.title?.ifBlank { parsedInitial.title } ?: parsedInitial.title)
    }
    val searchBtnFocus = remember { FocusRequester() }
    LaunchedEffect(entry.path) {
        delay(60L)
        runCatching { searchBtnFocus.requestFocus() }
    }

    val fieldColors = OutlinedTextFieldDefaults.colors(
        focusedBorderColor = AmberCinema,
        unfocusedBorderColor = BorderSubtle,
        focusedTextColor = Color.White,
        unfocusedTextColor = Color.White,
        focusedLabelColor = AmberCinema,
        unfocusedLabelColor = TextMuted,
        cursorColor = AmberCinema
    )

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.84f)
                .padding(vertical = 24.dp),
            shape = RoundedCornerShape(12.dp),
            color = SurfaceDark,
            border = BorderStroke(1.dp, AmberCinema)
        ) {
            Column(modifier = Modifier.padding(24.dp)) {
                Text(
                    text = "Corregir portada e información",
                    color = Color.White,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = entry.name,
                    color = TextMuted,
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                Spacer(Modifier.height(14.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedTextField(
                        value = query,
                        onValueChange = { query = it },
                        label = { Text("Título de la película o serie") },
                        singleLine = true,
                        colors = fieldColors,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(onSearch = { onSearch(query) }),
                        modifier = Modifier.weight(1f)
                    )
                    TvActionButton(
                        text = if (searching) "Buscando…" else "Buscar",
                        primary = true,
                        modifier = Modifier.focusRequester(searchBtnFocus),
                        onClick = { onSearch(query) }
                    )
                }

                Spacer(Modifier.height(14.dp))
                when {
                    !hasTmdbKey -> Column(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 18.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = "Configura tu clave gratuita de themoviedb.org en Ajustes para buscar y fijar portadas exactas.",
                            color = AmberCinema,
                            fontSize = 14.sp,
                            textAlign = TextAlign.Center
                        )
                        Spacer(Modifier.height(14.dp))
                        TvActionButton(
                            text = "Abrir Ajustes de TMDB",
                            primary = true,
                            onClick = onOpenSettings
                        )
                    }
                    searching -> Box(
                        modifier = Modifier.fillMaxWidth().height(120.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("Buscando en themoviedb.org…", color = TextMuted, fontSize = 14.sp)
                    }
                    !searchError.isNullOrBlank() -> Box(
                        modifier = Modifier.fillMaxWidth().height(90.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = searchError,
                            color = Color(0xFFF87171),
                            fontSize = 13.sp,
                            textAlign = TextAlign.Center
                        )
                    }
                    candidates.isEmpty() -> Box(
                        modifier = Modifier.fillMaxWidth().height(90.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            if (searched) {
                                "Sin resultados en TMDB para «$query». Prueba otro título o quita el año."
                            } else {
                                "Pulsa «Buscar» para elegir manualmente la portada y ficha correcta en themoviedb.org."
                            },
                            color = TextMuted,
                            fontSize = 13.sp
                        )
                    }
                    else -> LazyColumn(
                        modifier = Modifier.fillMaxWidth().heightIn(max = 290.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(candidates, key = { "${it.kind}-${it.title}-${it.year}-${it.posterUrl}" }) { cand ->
                            var previewBmp by remember(cand.posterUrl) { mutableStateOf<Bitmap?>(null) }
                            var rowFocused by remember { mutableStateOf(false) }
                            LaunchedEffect(cand.posterUrl) {
                                if (cand.posterUrl.isNotBlank()) {
                                    previewBmp = loadRemotePreview(cand.posterUrl)
                                }
                            }
                            val subMeta = buildList {
                                cand.year?.let { add(it.toString()) }
                                add(if (cand.kind == "tv" || cand.kind == "series") "Serie" else "Película")
                                cand.rating?.let { add(String.format(Locale.US, "%.1f / 10", it)) }
                                if (cand.source.isNotBlank()) add(cand.source)
                            }.joinToString(" · ")

                            Surface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .onFocusChanged { rowFocused = it.isFocused }
                                    .focusable()
                                    .clickable { onPickCandidate(cand) },
                                shape = RoundedCornerShape(8.dp),
                                color = if (rowFocused) Color(0xFF1A1D26) else SurfaceElevated,
                                border = if (rowFocused) BorderStroke(2.dp, AmberCinema) else BorderStroke(1.dp, BorderSubtle)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(width = 48.dp, height = 72.dp)
                                            .clip(RoundedCornerShape(6.dp))
                                            .background(Color(0xFF0E1016)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        if (previewBmp != null) {
                                            Image(
                                                bitmap = previewBmp!!.asImageBitmap(),
                                                contentDescription = cand.title,
                                                contentScale = ContentScale.Crop,
                                                modifier = Modifier.fillMaxSize()
                                            )
                                        } else {
                                            Text("IMG", color = TextMuted, fontSize = 10.sp, fontFamily = FontFamily.Monospace)
                                        }
                                    }
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = cand.title,
                                            color = if (rowFocused) AmberCinema else Color.White,
                                            fontSize = 15.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = subMeta,
                                            color = AmberCinema,
                                            fontSize = 11.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        if (cand.overview.isNotBlank()) {
                                            Spacer(Modifier.height(2.dp))
                                            Text(
                                                text = cand.overview,
                                                color = TextMuted,
                                                fontSize = 11.sp,
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                Spacer(Modifier.height(16.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (currentMeta?.manualOverride == true) {
                        TvActionButton(
                            text = "Restablecer automática",
                            onClick = onResetOverride
                        )
                    } else {
                        Spacer(Modifier.width(1.dp))
                    }
                    TvActionButton(text = "Cancelar", onClick = onDismiss)
                }
            }
        }
    }
}

@Composable
fun BrowserScreen(
    sourceTitle: String,
    protocolLabel: String,
    currentPath: String,
    loading: Boolean,
    errorMsg: String?,
    videoOnly: Boolean,
    listView: Boolean,
    entries: List<BrowserEntry>,
    allSiblings: List<BrowserEntry>,
    metadataMap: Map<String, MediaMetadata>,
    posterRevision: Int,
    folderCoversLookup: (BrowserEntry) -> List<String>,
    loadPosterBitmap: (String) -> Bitmap?,
    loadRemotePreview: suspend (String) -> Bitmap?,
    progressLookup: (BrowserEntry) -> PlaybackProgress?,
    resumeCandidate: Pair<BrowserEntry, PlaybackProgress>?,
    hasTmdbKey: Boolean,
    editingEntry: BrowserEntry?,
    editCandidates: List<MediaMetadata>,
    editSearching: Boolean,
    editSearched: Boolean,
    editSearchError: String?,
    onToggleVideoOnly: () -> Unit,
    onToggleListView: () -> Unit,
    onShuffleFolder: () -> Unit,
    onEditEntry: (BrowserEntry) -> Unit,
    onSearchCandidates: (String) -> Unit,
    onPickCandidate: (MediaMetadata) -> Unit,
    onResetOverride: () -> Unit,
    onOpenSettings: () -> Unit,
    onDismissEdit: () -> Unit,
    onBackToSources: () -> Unit,
    onGoUp: () -> Unit,
    onRefresh: () -> Unit,
    onSelectEntry: (BrowserEntry) -> Unit,
    onConfirmResume: (Boolean) -> Unit,
    onDismissResume: () -> Unit
) {
    var focusedEntry by remember(currentPath, videoOnly, listView) { mutableStateOf<BrowserEntry?>(null) }
    val activePreview = focusedEntry?.takeIf { e -> entries.any { it.path == e.path } } ?: entries.firstOrNull()
    val hasVideosInFolder = entries.any { it.isVideo }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(OledBg)
            .padding(horizontal = 36.dp, vertical = 20.dp)
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = "$sourceTitle · $protocolLabel",
                    color = AmberCinema,
                    fontSize = 12.sp,
                    fontFamily = FontFamily.Monospace
                )
                Text(
                    text = currentPath.ifBlank { "/" },
                    color = Color.White,
                    fontSize = 21.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (hasVideosInFolder) {
                        TvActionButton(
                            text = "Aleatorio",
                            primary = true,
                            onClick = onShuffleFolder
                        )
                    }
                    if (activePreview != null && activePreview.isVideo) {
                        TvActionButton(
                            text = "Corregir",
                            onClick = { onEditEntry(activePreview) }
                        )
                    }
                    TvActionButton(
                        text = if (listView) "Portadas" else "Lista",
                        onClick = onToggleListView
                    )
                    TvActionButton(
                        text = if (videoOnly) "Solo vídeos: Sí" else "Solo vídeos",
                        primary = videoOnly && !hasVideosInFolder,
                        onClick = onToggleVideoOnly
                    )
                    if (!hasTmdbKey) {
                        TvActionButton(
                            text = "TMDB",
                            onClick = onOpenSettings
                        )
                    }
                    TvActionButton(text = "Fuentes", onClick = onBackToSources)
                    TvActionButton(text = "Subir", onClick = onGoUp)
                    TvActionButton(text = "Actualizar", onClick = onRefresh)
                }
            }

            // Ficha compacta del elemento enfocado (altura fija para evitar saltos en el grid)
            Spacer(Modifier.height(10.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(68.dp)
                    .background(SurfaceDark, RoundedCornerShape(10.dp))
                    .padding(horizontal = 16.dp, vertical = 9.dp),
                contentAlignment = Alignment.CenterStart
            ) {
                if (activePreview == null) {
                    Text(
                        text = if (loading) "Leyendo carpeta en directo…" else "Selecciona un vídeo para ver su ficha.",
                        color = TextMuted,
                        fontSize = 13.sp
                    )
                } else if (activePreview.isDirectory) {
                    val covers = folderCoversLookup(activePreview)
                    Column {
                        Text(
                            text = activePreview.name,
                            color = Color.White,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = if (covers.isEmpty()) {
                                "Carpeta · Pulsa OK para abrir"
                            } else {
                                "Carpeta · ${covers.size} portadas guardadas · Pulsa OK para abrir"
                            },
                            color = TextMuted,
                            fontSize = 12.sp
                        )
                    }
                } else {
                    val parsed = remember(activePreview.name) { MediaTitleParser.parse(activePreview.name) }
                    val meta = metadataMap[activePreview.path]
                    val subs = MediaFormats.findMatchingSubtitles(activePreview.name, allSiblings)
                    val prog = progressLookup(activePreview)
                    val displayTitle = meta?.title?.ifBlank { parsed.title } ?: parsed.title
                    val infoParts = buildList {
                        val yr = meta?.year ?: parsed.year
                        if (yr != null) add(yr.toString())
                        if (!meta?.genre.isNullOrBlank()) add(meta!!.genre)
                        meta?.rating?.let { add(String.format(Locale.US, "%.1f / 10", it)) }
                        val sz = MediaFormats.formatSize(activePreview.sizeBytes)
                        if (sz.isNotBlank()) add(sz)
                        if (subs.isNotEmpty()) {
                            add("Sub: ${subs.joinToString("/") { MediaFormats.extensionOf(it.name).uppercase() }}")
                        }
                        if (prog != null) add("Reanudar ${MediaFormats.formatTime(prog.positionSec)}")
                        if (!meta?.source.isNullOrBlank()) add(meta!!.source)
                        if (meta?.manualOverride == true) add("Fija")
                    }
                    Column {
                        Row(
                            verticalAlignment = Alignment.Bottom,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                text = displayTitle,
                                color = Color.White,
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false)
                            )
                            Text(
                                text = infoParts.joinToString(" · "),
                                color = AmberCinema,
                                fontSize = 12.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = meta?.overview?.takeIf { it.isNotBlank() }
                                ?: if (!hasTmdbKey) {
                                    "Sin clave de themoviedb.org · Pulsa «TMDB» arriba para configurarla y descargar portadas."
                                } else {
                                    "Archivo: ${activePreview.name} · Mantén OK o pulsa Corregir para editar portada"
                                },
                            color = TextMuted,
                            fontSize = 12.sp,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            lineHeight = 15.sp
                        )
                    }
                }
            }

            Spacer(Modifier.height(12.dp))

            when {
                loading -> Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text("Leyendo carpeta en directo…", color = TextMuted, fontSize = 15.sp)
                }
                !errorMsg.isNullOrBlank() -> Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("No se pudo abrir la carpeta", color = Color(0xFFF87171), fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                        Spacer(Modifier.height(6.dp))
                        Text(errorMsg, color = TextMuted, fontSize = 13.sp)
                        Spacer(Modifier.height(16.dp))
                        TvActionButton(text = "Reintentar", primary = true, onClick = onRefresh)
                    }
                }
                entries.isEmpty() -> Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(
                        if (videoOnly) {
                            "No hay vídeos en esta carpeta. Desactiva «Solo vídeos» para ver las subcarpetas."
                        } else {
                            "No hay carpetas ni vídeos compatibles en esta ruta."
                        },
                        color = TextMuted,
                        fontSize = 14.sp
                    )
                }
                listView -> {
                    val folders = entries.filter { it.isDirectory }
                    val videos = entries.filter { it.isVideo }
                    LazyColumn(
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        contentPadding = PaddingValues(bottom = 24.dp),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        items(folders, key = { "ldir-${it.path}" }) { entry ->
                            TvCompactFolderRow(
                                title = entry.name,
                                coverPaths = folderCoversLookup(entry),
                                posterRevision = posterRevision,
                                loadPosterBitmap = loadPosterBitmap,
                                onFocus = { focusedEntry = entry },
                                onClick = { onSelectEntry(entry) }
                            )
                        }
                        items(videos, key = { "lvid-${it.path}" }) { entry ->
                            val parsed = remember(entry.name) { MediaTitleParser.parse(entry.name) }
                            val meta = metadataMap[entry.path]
                            val posterBmp = remember(meta?.posterPath, meta?.fetchedAt, posterRevision) {
                                meta?.posterPath?.takeIf { it.isNotBlank() }?.let { loadPosterBitmap(it) }
                            }
                            val prog = progressLookup(entry)
                            val progPct = if (prog != null && prog.durationSec > 0.0) {
                                (prog.positionSec / prog.durationSec).toFloat().coerceIn(0f, 1f)
                            } else {
                                null
                            }
                            val subs = MediaFormats.findMatchingSubtitles(entry.name, allSiblings)
                            val displayTitle = meta?.title?.ifBlank { parsed.title } ?: parsed.title
                            val infoLine = buildList {
                                val yr = meta?.year ?: parsed.year
                                if (yr != null) add(yr.toString())
                                if (!meta?.genre.isNullOrBlank()) add(meta!!.genre)
                                meta?.rating?.let { add(String.format(Locale.US, "%.1f / 10", it)) }
                                add(MediaFormats.extensionOf(entry.name).uppercase())
                                val sz = MediaFormats.formatSize(entry.sizeBytes)
                                if (sz.isNotBlank()) add(sz)
                                if (subs.isNotEmpty()) add("Sub")
                                if (prog != null) add(MediaFormats.formatTime(prog.positionSec))
                                if (meta?.manualOverride == true) add("Fija")
                            }.joinToString(" · ")

                            TvCompactVideoRow(
                                title = displayTitle,
                                infoLine = infoLine,
                                overview = meta?.overview?.takeIf { it.isNotBlank() } ?: entry.name,
                                posterBitmap = posterBmp,
                                progressFraction = progPct,
                                onFocus = { focusedEntry = entry },
                                onClick = { onSelectEntry(entry) },
                                onLongClick = { onEditEntry(entry) }
                            )
                        }
                    }
                }
                else -> {
                    val folders = entries.filter { it.isDirectory }
                    val videos = entries.filter { it.isVideo }
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(4),
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                        contentPadding = PaddingValues(bottom = 28.dp),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        items(
                            items = folders,
                            key = { "dir-${it.path}" }
                        ) { entry ->
                            FolderMosaicCard(
                                title = entry.name,
                                coverPaths = folderCoversLookup(entry),
                                posterRevision = posterRevision,
                                loadPosterBitmap = loadPosterBitmap,
                                onFocus = { focusedEntry = entry },
                                onClick = { onSelectEntry(entry) }
                            )
                        }
                        items(
                            items = videos,
                            key = { "vid-${it.path}" }
                        ) { entry ->
                            val parsed = remember(entry.name) { MediaTitleParser.parse(entry.name) }
                            val meta = metadataMap[entry.path]
                            val posterBmp = remember(meta?.posterPath, meta?.fetchedAt, posterRevision) {
                                meta?.posterPath?.takeIf { it.isNotBlank() }?.let { loadPosterBitmap(it) }
                            }
                            val prog = progressLookup(entry)
                            val progPct = if (prog != null && prog.durationSec > 0.0) {
                                (prog.positionSec / prog.durationSec).toFloat().coerceIn(0f, 1f)
                            } else {
                                null
                            }
                            val displayTitle = meta?.title?.ifBlank { parsed.title } ?: parsed.title
                            val caption = buildList {
                                val yr = meta?.year ?: parsed.year
                                if (yr != null) add(yr.toString())
                                add(MediaFormats.extensionOf(entry.name).uppercase())
                                if (prog != null) add(MediaFormats.formatTime(prog.positionSec))
                                if (meta?.manualOverride == true) add("Fija")
                            }.joinToString(" · ")

                            TvPosterCard(
                                title = displayTitle,
                                caption = caption,
                                posterBitmap = posterBmp,
                                progressFraction = progPct,
                                onFocus = { focusedEntry = entry },
                                onClick = { onSelectEntry(entry) },
                                onLongClick = { onEditEntry(entry) }
                            )
                        }
                    }
                }
            }
        }

        if (editingEntry != null) {
            EditMetadataDialog(
                entry = editingEntry,
                currentMeta = metadataMap[editingEntry.path],
                hasTmdbKey = hasTmdbKey,
                candidates = editCandidates,
                searching = editSearching,
                searched = editSearched,
                searchError = editSearchError,
                loadRemotePreview = loadRemotePreview,
                onSearch = onSearchCandidates,
                onPickCandidate = onPickCandidate,
                onResetOverride = onResetOverride,
                onOpenSettings = onOpenSettings,
                onDismiss = onDismissEdit
            )
        }

        if (resumeCandidate != null) {
            val (entry, progress) = resumeCandidate
            val resumeFocus = remember { FocusRequester() }
            LaunchedEffect(entry.path) {
                delay(60L)
                runCatching { resumeFocus.requestFocus() }
            }
            Dialog(
                onDismissRequest = onDismissResume,
                properties = DialogProperties(usePlatformDefaultWidth = false)
            ) {
                Surface(
                    modifier = Modifier.padding(horizontal = 48.dp),
                    shape = RoundedCornerShape(12.dp),
                    color = SurfaceDark,
                    border = BorderStroke(1.dp, AmberCinema)
                ) {
                    Column(modifier = Modifier.padding(28.dp)) {
                        Text(
                            entry.name,
                            color = Color.White,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(Modifier.height(8.dp))
                        Text(
                            "Guardado en ${MediaFormats.formatTime(progress.positionSec)} de ${MediaFormats.formatTime(progress.durationSec)}.",
                            color = TextMuted,
                            fontSize = 14.sp
                        )
                        Spacer(Modifier.height(20.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            TvActionButton(
                                text = "Reanudar ${MediaFormats.formatTime(progress.positionSec)}",
                                primary = true,
                                modifier = Modifier.focusRequester(resumeFocus),
                                onClick = { onConfirmResume(true) }
                            )
                            TvActionButton(text = "Empezar de cero", onClick = { onConfirmResume(false) })
                            TvActionButton(text = "Cancelar", onClick = onDismissResume)
                        }
                    }
                }
            }
        }
    }
}

private fun scrubStepSeconds(repeatCount: Int): Double = when {
    repeatCount >= 9 -> 1200.0 // 20 min
    repeatCount >= 5 -> 900.0  // 15 min
    repeatCount >= 2 -> 600.0  // 10 min
    else -> 300.0              // 5 min
}

/**
 * Barra de tiempo enfocable para mando Android TV:
 * Izquierda/Derecha saltan 5 min y aceleran progresivamente (5 -> 10 -> 15 -> 20 min)
 * mientras se mantiene pulsada la flecha; el salto se aplica al soltar para no saturar la red.
 */
@Composable
fun TvSeekBar(
    positionSec: Double,
    durationSec: Double,
    focusRequester: FocusRequester,
    onInteract: () -> Unit,
    onScrubbingChange: (Boolean) -> Unit,
    onCommitSeek: (Double) -> Unit,
    onTogglePause: () -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    var scrubbing by remember { mutableStateOf(false) }
    var previewSec by remember { mutableDoubleStateOf(positionSec) }
    var activeStepLabel by remember { mutableStateOf("") }

    LaunchedEffect(positionSec, scrubbing) {
        if (!scrubbing) {
            previewSec = positionSec
        }
    }

    val shownSec = if (scrubbing) previewSec else positionSec
    val pct = if (durationSec > 0.0) (shownSec / durationSec).toFloat().coerceIn(0f, 1f) else 0f

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .focusRequester(focusRequester)
            .onFocusChanged { state ->
                focused = state.isFocused
                if (state.isFocused) {
                    onInteract()
                } else if (scrubbing) {
                    val target = previewSec
                    scrubbing = false
                    activeStepLabel = ""
                    onScrubbingChange(false)
                    onCommitSeek(target)
                }
            }
            .onPreviewKeyEvent { keyEvent ->
                val native = keyEvent.nativeKeyEvent
                val code = native.keyCode
                if (!focused || durationSec <= 0.0) return@onPreviewKeyEvent false

                when (code) {
                    KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT -> {
                        if (native.action == KeyEvent.ACTION_DOWN) {
                            onInteract()
                            val dir = if (code == KeyEvent.KEYCODE_DPAD_RIGHT) 1.0 else -1.0
                            val step = scrubStepSeconds(native.repeatCount)
                            val base = if (scrubbing) previewSec else positionSec
                            val next = (base + dir * step).coerceIn(0.0, durationSec)
                            if (!scrubbing) {
                                scrubbing = true
                                onScrubbingChange(true)
                            }
                            previewSec = next
                            val mins = (step / 60.0).toInt()
                            activeStepLabel = if (dir > 0) "+$mins min" else "-$mins min"
                            true
                        } else if (native.action == KeyEvent.ACTION_UP) {
                            if (scrubbing) {
                                val target = previewSec
                                scrubbing = false
                                activeStepLabel = ""
                                onScrubbingChange(false)
                                onCommitSeek(target)
                                onInteract()
                            }
                            true
                        } else {
                            false
                        }
                    }
                    KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> {
                        if (native.action == KeyEvent.ACTION_UP) {
                            onInteract()
                            if (scrubbing) {
                                val target = previewSec
                                scrubbing = false
                                activeStepLabel = ""
                                onScrubbingChange(false)
                                onCommitSeek(target)
                            } else {
                                onTogglePause()
                            }
                        }
                        true
                    }
                    else -> false
                }
            }
            .focusable()
            .padding(vertical = 8.dp)
    ) {
        if (focused || scrubbing) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (scrubbing) {
                        "${MediaFormats.formatTime(positionSec)} -> ${MediaFormats.formatTime(previewSec)} ($activeStepLabel)"
                    } else {
                        "Barra rápida: Izq / Der ±5 min (mantén para acelerar)"
                    },
                    color = AmberCinema,
                    fontSize = 12.sp,
                    fontFamily = FontFamily.Monospace
                )
                Text(
                    text = if (scrubbing) "Suelta para saltar" else "Abajo: controles",
                    color = TextMuted,
                    fontSize = 11.sp
                )
            }
        }

        val trackHeight = if (focused) 10.dp else 5.dp
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(if (focused) 18.dp else 10.dp),
            contentAlignment = Alignment.CenterStart
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(trackHeight)
                    .clip(RoundedCornerShape(99.dp))
                    .background(if (focused) Color(0x4DFFFFFF) else Color(0x33FFFFFF))
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(pct)
                        .fillMaxHeight()
                        .background(AmberCinema)
                )
            }
            if (focused) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (pct > 0f) {
                        Spacer(Modifier.weight(pct.coerceAtLeast(0.001f)))
                    }
                    Box(
                        modifier = Modifier
                            .size(16.dp)
                            .clip(CircleShape)
                            .background(Color.White)
                    )
                    if (pct < 1f) {
                        Spacer(Modifier.weight((1f - pct).coerceAtLeast(0.001f)))
                    }
                }
            }
        }
    }
}
