import JSZip from 'jszip';
import { MediaSource, PlayerSettings } from '../types/kinevo';

export interface GeneratedProjectFile {
  path: string;
  label: string;
  language: 'kotlin' | 'xml' | 'ini' | 'yaml' | 'markdown';
  summary: string;
  content: string;
}

export function buildMpvConf(settings: PlayerSettings): string {
  const spdifCodecs = [
    settings.passthroughAC3 ? 'ac3' : '',
    settings.passthroughEAC3 ? 'eac3' : '',
    settings.passthroughDTSHD ? 'dts-hd,dts' : '',
    settings.passthroughTrueHD ? 'truehd' : '',
  ]
    .filter(Boolean)
    .join(',');

  const audioSection =
    settings.audioOutput === 'pcm-stereo'
      ? `audio-channels=stereo\n# Salida PCM directa compatible con cualquier barra o TV`
      : `audio-spdif=${spdifCodecs || 'ac3,eac3'}\nao=audiotrack`;

  return `# Kinevo — Perfil generado para TCL C725
# Hardware: Realtek RTD2851 · 4x Cortex-A55 · 2 GB DDR3 RAM · Android TV 11
# Red configurada: ${settings.networkLink === 'ethernet100' ? 'Ethernet 100 Mbps' : 'Wi-Fi 5 GHz (802.11ac)'}

# Aceleración por hardware segura para Realtek RTD2851
hwdec=${settings.hwDecMode}
hwdec-codecs=all
vo=gpu-next
gpu-api=opengl
gpu-context=android
opengl-es=yes

# Gestión de caché anti-saturación (evita cierres por OOM en 2 GB RAM)
cache=yes
cache-pause=yes
cache-pause-initial=yes
cache-pause-wait=1.5
demuxer-max-bytes=${settings.demuxerMaxMb}MiB
demuxer-max-back-bytes=${settings.demuxerBackMb}MiB
demuxer-readahead-secs=${settings.readaheadSeconds}
demuxer-lavf-buffersize=65536
stream-buffer-size=4MiB
force-seekable=yes
hr-seek=no
hr-seek-framedrop=yes

# Tolerancia de red SMB / NFS
network-timeout=25
stream-lavf-o=reconnect=${settings.autoReconnect ? '1' : '0'},reconnect_streamed=${settings.autoReconnect ? '1' : '0'},reconnect_delay_max=4

# Audio y sincronización HDMI eARC
${audioSection}
audio-delay=${(settings.audioDelayMs / 1000).toFixed(3)}
alang=${settings.preferredAudioLang},spa,es,eng,en,jpn
audio-pitch-correction=yes

# Subtítulos avanzados (ASS / SSA / PGS / SRT)
sub-auto=${settings.autoLoadExternalSubs ? 'fuzzy' : 'no'}
sub-ass=yes
sub-ass-override=${settings.overrideAssFonts ? 'force' : 'no'}
sub-ass-style-overrides=Kerning=yes
embeddedfonts=yes
sub-scale=${(settings.subtitleScale / 100).toFixed(2)}
sub-margin-y=${Math.round(settings.subtitleMarginPct * 10)}
sub-delay=${(settings.subtitleDelayMs / 1000).toFixed(3)}
slang=${settings.preferredSubLang},es,spa,eng,en
sub-fix-timing=yes

# Fluidez y rango dinámico
video-sync=display-resample
interpolation=no
tone-mapping=auto
target-colorspace-hint=yes
`;
}

export function generateAndroidTvProject(
  settings: PlayerSettings,
  sources: MediaSource[],
): GeneratedProjectFile[] {
  const mpvConf = buildMpvConf(settings);
  const safeSourcesKt = sources
    .map((s) => {
      const escapedName = s.name.replace(/"/g, '\\"');
      const escapedHost = s.host.replace(/"/g, '\\"');
      const escapedPath = s.sharePath.replace(/"/g, '\\"');
      return `        MediaSourceConfig(
            id = "${s.id}",
            name = "${escapedName}",
            protocol = SourceProtocol.${s.protocol},
            version = "${s.protocolVersion}",
            host = "${escapedHost}",
            sharePath = "${escapedPath}",
            port = ${s.port},
            username = "${s.username}"
        )`;
    })
    .join(',\n');

  const files: GeneratedProjectFile[] = [
    {
      path: 'app/src/main/assets/mpv.conf',
      label: 'mpv.conf (TCL C725)',
      language: 'ini',
      summary: 'Configuración viva del motor libmpv generada con tus límites de caché, audio eARC y subtítulos.',
      content: mpvConf,
    },
    {
      path: 'app/src/main/AndroidManifest.xml',
      label: 'AndroidManifest.xml',
      language: 'xml',
      summary: 'Declara compatibilidad Leanback para Android TV, red LAN, USB externo y apertura de MKV/MP4/AVI.',
      content: `<?xml version="1.0" encoding="utf-8"?>
<manifest xmlns:android="http://schemas.android.com/apk/res/android">

    <uses-permission android:name="android.permission.INTERNET" />
    <uses-permission android:name="android.permission.ACCESS_NETWORK_STATE" />
    <uses-permission android:name="android.permission.READ_EXTERNAL_STORAGE" android:maxSdkVersion="32" />
    <uses-permission android:name="android.permission.READ_MEDIA_VIDEO" />

    <uses-feature android:name="android.software.leanback" android:required="true" />
    <uses-feature android:name="android.hardware.touchscreen" android:required="false" />
    <uses-feature android:name="android.hardware.usb.host" android:required="false" />

    <application
        android:name=".KinevoApp"
        android:allowBackup="true"
        android:banner="@drawable/kinevo_banner"
        android:icon="@mipmap/ic_launcher"
        android:label="Kinevo"
        android:largeHeap="false"
        android:supportsRtl="true"
        android:theme="@style/Theme.Kinevo"
        android:usesCleartextTraffic="true">

        <activity
            android:name=".MainActivity"
            android:configChanges="keyboard|keyboardHidden|navigation|screenSize|smallestScreenSize|uiMode"
            android:exported="true"
            android:launchMode="singleTask"
            android:screenOrientation="landscape">
            <intent-filter>
                <action android:name="android.intent.action.MAIN" />
                <category android:name="android.intent.category.LEANBACK_LAUNCHER" />
            </intent-filter>
            <intent-filter>
                <action android:name="android.intent.action.VIEW" />
                <category android:name="android.intent.category.DEFAULT" />
                <data android:mimeType="video/*" />
                <data android:mimeType="application/x-matroska" />
            </intent-filter>
        </activity>
    </application>
</manifest>
`,
    },
    {
      path: 'settings.gradle.kts',
      label: 'settings.gradle.kts',
      language: 'kotlin',
      summary: 'Repositorios de dependencias Android TV, JitPack y Maven Central.',
      content: `pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
        maven("https://jitpack.io")
    }
}

rootProject.name = "Kinevo"
include(":app")
`,
    },
    {
      path: 'build.gradle.kts',
      label: 'build.gradle.kts (raíz)',
      language: 'kotlin',
      summary: 'Versiones de Android Gradle Plugin y Kotlin para compilar el proyecto.',
      content: `plugins {
    id("com.android.application") version "8.5.2" apply false
    id("org.jetbrains.kotlin.android") version "2.0.20" apply false
    id("org.jetbrains.kotlin.plugin.compose") version "2.0.20" apply false
}
`,
    },
    {
      path: 'app/build.gradle.kts',
      label: 'app/build.gradle.kts',
      language: 'kotlin',
      summary: 'Dependencias Compose para TV, libmpv (FFmpeg + libass), SMBj para SMBv3 y filtros ABI.',
      content: `plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "tv.kinevo.player"
    compileSdk = 34

    defaultConfig {
        applicationId = "tv.kinevo.player"
        minSdk = 26
        targetSdk = 34
        versionCode = 1
        versionName = "1.0.0"

        ndk {
            // TCL C725 usa Android TV 32-bit/64-bit sobre Cortex-A55
            abiFilters += listOf("armeabi-v7a", "arm64-v8a")
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
        debug {
            applicationIdSuffix = ".debug"
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
    buildFeatures {
        compose = true
    }
    packaging {
        resources.excludes += setOf("/META-INF/{AL2.0,LGPL2.1}", "META-INF/DEPENDENCIES")
    }
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2024.09.00"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.activity:activity-compose:1.9.2")
    implementation("androidx.tv:tv-material:1.0.0")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.5")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.8.1")

    // Motor universal: FFmpeg + libass (ASS/SSA/PGS) + MediaCodec
    // Sustituye la versión según tu build precompilada de mpv-android o AAR local en app/libs/
    implementation(fileTree(mapOf("dir" to "libs", "include" to listOf("*.aar", "*.jar"))))

    // Cliente SMBv2/SMBv3 para streaming con lectura en paralelo sin saturar RAM
    implementation("com.hierynomus:smbj:0.13.0")

    // Soporte de almacenamiento USB (Storage Access Framework)
    implementation("androidx.documentfile:documentfile:1.0.1")
}
`,
    },
    {
      path: 'app/src/main/java/tv/kinevo/player/engine/KinevoMpvEngine.kt',
      label: 'KinevoMpvEngine.kt',
      language: 'kotlin',
      summary: 'Inicialización de libmpv ajustada para el Realtek RTD2851 con rebobinado rápido y eARC.',
      content: `package tv.kinevo.player.engine

import android.content.Context
import android.view.Surface
import java.io.File

/**
 * Configura libmpv con los límites de memoria y decodificación del TCL C725.
 * Mantén largeHeap=false y la caché combinada por debajo de 160-180 MiB en 2 GB DDR3 RAM.
 */
object KinevoMpvEngine {

    const val DEMUXER_MAX_BYTES = "${settings.demuxerMaxMb}MiB"
    const val DEMUXER_BACK_BYTES = "${settings.demuxerBackMb}MiB"
    const val READAHEAD_SECONDS = "${settings.readaheadSeconds}"
    const val HWDEC_MODE = "${settings.hwDecMode}"

    fun installConfigIfNeeded(context: Context): File {
        val confDir = File(context.filesDir, "mpv").apply { mkdirs() }
        val confFile = File(confDir, "mpv.conf")
        context.assets.open("mpv.conf").use { input ->
            confFile.outputStream().use { output -> input.copyTo(output) }
        }
        return confFile
    }

    fun recommendedOptions(): Map<String, String> = mapOf(
        "hwdec" to HWDEC_MODE,
        "demuxer-max-bytes" to DEMUXER_MAX_BYTES,
        "demuxer-max-back-bytes" to DEMUXER_BACK_BYTES,
        "demuxer-readahead-secs" to READAHEAD_SECONDS,
        "cache" to "yes",
        "force-seekable" to "yes",
        "hr-seek" to "no",
        "sub-ass" to "yes",
        "sub-auto" to "${settings.autoLoadExternalSubs ? 'fuzzy' : 'no'}",
        "sub-scale" to "${(settings.subtitleScale / 100).toFixed(2)}",
        "audio-delay" to "${(settings.audioDelayMs / 1000).toFixed(3)}",
        "sub-delay" to "${(settings.subtitleDelayMs / 1000).toFixed(3)}",
        "slang" to "${settings.preferredSubLang},es,spa,eng",
        "alang" to "${settings.preferredAudioLang},spa,es,eng"
    )

    fun attachSurface(@Suppress("UNUSED_PARAMETER") surface: Surface) {
        // Aquí enlazas MPVLib.attachSurface(surface) usando el AAR de libmpv
    }
}
`,
    },
    {
      path: 'app/src/main/java/tv/kinevo/player/network/NetworkSourceRepository.kt',
      label: 'NetworkSourceRepository.kt',
      language: 'kotlin',
      summary: 'Perfiles SMB/NFS/USB exportados (sin contraseñas) y contrato del proxy de lectura HTTP local.',
      content: `package tv.kinevo.player.network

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

/**
 * Recomendación para TCL C725:
 * Para rebobinar y avanzar en remuxes 4K sin saturar la memoria, expón el archivo
 * remoto mediante un servidor HTTP local en 127.0.0.1 con soporte de Range headers
 * (lectura por bloques de 2-4 MB), en lugar de precargar el archivo completo.
 */
object NetworkSourceRepository {
    val defaultSources: List<MediaSourceConfig> = listOf(
${safeSourcesKt}
    )

    fun buildPlaybackUri(source: MediaSourceConfig, relativePath: String): String {
        val cleanPath = relativePath.trimStart('/')
        return when (source.protocol) {
            SourceProtocol.NFS -> "nfs://\${source.host}\${source.sharePath}/\$cleanPath"
            SourceProtocol.SMB -> "http://127.0.0.1:8787/smb/\${source.id}/\$cleanPath"
            SourceProtocol.USB -> "\${source.sharePath}/\$cleanPath"
            SourceProtocol.LOCAL -> cleanPath
        }
    }
}
`,
    },
    {
      path: 'app/src/main/java/tv/kinevo/player/MainActivity.kt',
      label: 'MainActivity.kt',
      language: 'kotlin',
      summary: 'Interfaz base Jetpack Compose for TV en negro OLED + ámbar con atajos del mando D-Pad.',
      content: `package tv.kinevo.player

import android.os.Bundle
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import tv.kinevo.player.engine.KinevoMpvEngine

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        KinevoMpvEngine.installConfigIfNeeded(this)

        setContent {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0xFF050507)),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = "Kinevo",
                        color = Color(0xFFF59E0B),
                        fontSize = 36.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = "Perfil activo: ${settings.hwDecMode} · Caché ${settings.demuxerMaxMb}MiB / -${settings.demuxerBackMb}MiB",
                        color = Color(0xFFA1A1AA),
                        fontSize = 14.sp
                    )
                }
            }
        }
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        return when (keyCode) {
            KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_MEDIA_REWIND -> {
                // seekBy(-10) usando keyframe rápido (hr-seek=no)
                true
            }
            KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> {
                // seekBy(+10) sin vaciar demuxer-max-back-bytes
                true
            }
            KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE -> {
                // togglePause()
                true
            }
            else -> super.onKeyDown(keyCode, event)
        }
    }
}
`,
    },
    {
      path: '.github/workflows/build-apk.yml',
      label: 'build-apk.yml (GitHub Actions)',
      language: 'yaml',
      summary: 'Compila automáticamente el archivo .apk en la nube al subir el proyecto a GitHub.',
      content: `name: Compilar Kinevo Android TV APK

on:
  workflow_dispatch:
  push:
    branches: [ main ]

jobs:
  build-apk:
    runs-on: ubuntu-latest
    steps:
      - name: Descargar repositorio
        uses: actions/checkout@v4

      - name: Configurar JDK 17
        uses: actions/setup-java@v4
        with:
          distribution: temurin
          java-version: 17

      - name: Configurar Gradle
        uses: gradle/actions/setup-gradle@v4

      - name: Compilar APK debug para TCL C725
        run: gradle assembleDebug --stacktrace

      - name: Publicar APK descargable
        uses: actions/upload-artifact@v4
        with:
          name: kinevo-tcl-c725-apk
          path: app/build/outputs/apk/debug/*.apk
`,
    },
    {
      path: 'README_TCL_C725.md',
      label: 'README_TCL_C725.md',
      language: 'markdown',
      summary: 'Guía paso a paso para compilar el APK, integrar el AAR de libmpv e instalarlo en tu TCL C725.',
      content: `# Kinevo — Guía de compilación nativa para TCL C725

## 1. Preparar el motor universal (libmpv + libass)
Este proyecto usa \`libmpv\` como motor universal porque decodifica prácticamente cualquier archivo (MKV, MP4, AVI, TS, M2TS, MOV) y renderiza subtítulos **ASS/SSA** y **PGS** de Blu-ray de forma nativa.

1. Descarga o compila el archivo \`libmpv.aar\` (desde \`mpv-android\` o \`libmpv-android-video-build\`) con soporte \`armeabi-v7a\` y \`arm64-v8a\`.
2. Colócalo dentro de la carpeta \`app/libs/\`.

## 2. Compilar el APK sin instalar Android Studio (GitHub Actions)
1. Sube esta carpeta descomprimida a un repositorio privado o público en GitHub.
2. Abre la pestaña **Actions** y ejecuta **Compilar Kinevo Android TV APK**.
3. Descarga el artefacto \`kinevo-tcl-c725-apk\` y obtendrás tu archivo \`.apk\`.

## 3. Instalar en tu TCL C725
- Activa **Opciones de desarrollador** (Ajustes → Sistema → Acerca de → pulsa 7 veces en Compilación) y permite fuentes desconocidas.
- Instala el APK desde un USB (con un explorador como FX o Solid Explorer) o por red con:
  \`\`\`bash
  adb connect <IP_DE_TU_TCL_C725>:5555
  adb install -r kinevo-debug.apk
  \`\`\`

## 4. Claves para evitar saturación en TCL C725
- **RAM total:** 2 GB DDR3. Mantén \`demuxer-max-bytes + demuxer-max-back-bytes\` por debajo de **160 MiB**.
- **Red física:** el puerto Ethernet del C725 es **100 Mbps**. Para remuxes 4K (> 75 Mbps), usa **Wi-Fi 5 GHz (802.11ac)** cerca del router.
- **Protocolo:** prioriza **NFSv3** sobre SMBv1/SMBv2 para bajar carga de CPU en el Realtek RTD2851.
- **Decodificación HW:** empieza siempre en \`mediacodec-copy\`; cambia a \`mediacodec\` solo si reproduces contenido 4K muy exigente sin filtros.
`,
    },
  ];

  return files;
}

export async function downloadAndroidTvZip(
  settings: PlayerSettings,
  sources: MediaSource[],
): Promise<void> {
  const zip = new JSZip();
  const files = generateAndroidTvProject(settings, sources);

  for (const file of files) {
    zip.file(file.path, file.content);
  }

  // Asegura la carpeta para el AAR de libmpv
  zip.file(
    'app/libs/COLOCA_AQUI_LIBMPV_AAR.txt',
    'Coloca aquí tu archivo mpv-android / libmpv .aar con ABIs armeabi-v7a y arm64-v8a antes de compilar el APK.\n',
  );

  const blob = await zip.generateAsync({ type: 'blob' });
  const url = URL.createObjectURL(blob);
  const a = document.createElement('a');
  a.href = url;
  a.download = 'kinevo-android-tv-tcl-c725.zip';
  document.body.appendChild(a);
  a.click();
  document.body.removeChild(a);
  URL.revokeObjectURL(url);
}
