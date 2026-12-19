package tv.kinevo.player.ui

import android.view.KeyEvent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.delay
import tv.kinevo.player.network.BrowserEntry
import tv.kinevo.player.network.DiscoveredHost
import tv.kinevo.player.network.MediaFormats
import tv.kinevo.player.network.NetworkServer
import tv.kinevo.player.network.PlaybackProgress
import tv.kinevo.player.network.SourceProtocol
import tv.kinevo.player.network.UsbVolume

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
    onAddServer: () -> Unit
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
                    text = "Lectura directa USB (/storage/*) y red SMBv2/v3 · NFSv3 sin copiar archivos",
                    color = TextMuted,
                    fontSize = 13.sp
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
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
fun BrowserScreen(
    sourceTitle: String,
    protocolLabel: String,
    currentPath: String,
    loading: Boolean,
    errorMsg: String?,
    entries: List<BrowserEntry>,
    allSiblings: List<BrowserEntry>,
    progressLookup: (BrowserEntry) -> PlaybackProgress?,
    resumeCandidate: Pair<BrowserEntry, PlaybackProgress>?,
    onBackToSources: () -> Unit,
    onGoUp: () -> Unit,
    onRefresh: () -> Unit,
    onSelectEntry: (BrowserEntry) -> Unit,
    onConfirmResume: (Boolean) -> Unit,
    onDismissResume: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(OledBg)
            .padding(horizontal = 40.dp, vertical = 26.dp)
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "$sourceTitle · $protocolLabel",
                        color = AmberCinema,
                        fontSize = 12.sp,
                        fontFamily = FontFamily.Monospace
                    )
                    Text(
                        text = currentPath.ifBlank { "/" },
                        color = Color.White,
                        fontSize = 22.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    TvActionButton(text = "Fuentes", onClick = onBackToSources)
                    TvActionButton(text = "Subir", onClick = onGoUp)
                    TvActionButton(text = "Actualizar", onClick = onRefresh)
                }
            }

            Spacer(Modifier.height(18.dp))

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
                    Text("No hay carpetas ni vídeos compatibles en esta ruta.", color = TextMuted, fontSize = 14.sp)
                }
                else -> LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(bottom = 24.dp)
                ) {
                    items(entries, key = { it.path }) { entry ->
                        val subs = if (entry.isVideo) MediaFormats.findMatchingSubtitles(entry.name, allSiblings) else emptyList()
                        val prog = if (entry.isVideo) progressLookup(entry) else null
                        val subtitleLine = when {
                            entry.isDirectory -> "Carpeta"
                            else -> buildString {
                                append(MediaFormats.formatSize(entry.sizeBytes))
                                if (subs.isNotEmpty()) append(" · Subtítulos: ${subs.joinToString(", ") { MediaFormats.extensionOf(it.name).uppercase() }}")
                                if (prog != null) append(" · Reanudar ${MediaFormats.formatTime(prog.positionSec)}")
                            }
                        }
                        TvCardRow(
                            title = entry.name,
                            subtitle = subtitleLine,
                            badge = if (entry.isDirectory) "CARPETA" else MediaFormats.extensionOf(entry.name).uppercase(),
                            onClick = { onSelectEntry(entry) }
                        )
                    }
                }
            }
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
