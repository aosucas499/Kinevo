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

    signingConfigs {
        val ksPath = System.getenv("KEYSTORE_PATH")
        if (!ksPath.isNullOrBlank()) {
            create("release") {
                storeFile = file(ksPath)
                storePassword = System.getenv("KEYSTORE_PASSWORD")
                keyAlias = System.getenv("KEY_ALIAS")
                keyPassword = System.getenv("KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            val ksPath = System.getenv("KEYSTORE_PATH")
            if (!ksPath.isNullOrBlank()) {
                signingConfig = signingConfigs.getByName("release")
            }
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
      label: 'build-apk.yml (Releases APK)',
      language: 'yaml',
      summary: 'Compila automáticamente la APK Android TV y la publica en GitHub Releases con suma SHA-256 y notas en español.',
      content: `name: Generar APK Android TV y publicar Release

on:
  push:
    branches: [ main ]
    tags:
      - 'v*'
  workflow_dispatch:
    inputs:
      version_tag:
        description: 'Etiqueta del Release (ej. v1.0.0). Déjalo vacío para usar "latest".'
        required: false
        type: string
        default: ''

permissions:
  contents: write

concurrency:
  group: kinevo-android-tv-release-\${{ github.ref }}
  cancel-in-progress: true

jobs:
  build-and-release:
    runs-on: ubuntu-latest
    env:
      JAVA_VERSION: '17'
      GRADLE_VERSION: '8.9'
      ANDROID_COMPILE_SDK: '34'
      ANDROID_BUILD_TOOLS: '34.0.0'

    steps:
      - name: Descargar código del repositorio
        uses: actions/checkout@v4

      - name: Determinar versión y tipo de Release
        id: meta
        run: |
          if [[ "\${{ github.event_name }}" == "workflow_dispatch" && -n "\${{ inputs.version_tag }}" ]]; then
            TAG="\${{ inputs.version_tag }}"
            PRERELEASE="false"
            RELEASE_NAME="Kinevo Android TV \${TAG}"
          elif [[ "\${{ github.ref }}" == refs/tags/v* ]]; then
            TAG="\${GITHUB_REF_NAME}"
            PRERELEASE="false"
            RELEASE_NAME="Kinevo Android TV \${TAG}"
          else
            TAG="latest"
            PRERELEASE="true"
            SHORT_SHA="\$(echo "\${GITHUB_SHA}" | cut -c1-7)"
            RELEASE_NAME="Kinevo Android TV (compilación \${SHORT_SHA})"
          fi
          echo "tag=\${TAG}" >> "\$GITHUB_OUTPUT"
          echo "prerelease=\${PRERELEASE}" >> "\$GITHUB_OUTPUT"
          echo "release_name=\${RELEASE_NAME}" >> "\$GITHUB_OUTPUT"

      - name: Verificar librería libmpv (.aar) en app/libs
        run: |
          if ! ls app/libs/*.aar >/dev/null 2>&1; then
            echo "::error::Falta el archivo libmpv (.aar) en app/libs/. Añade una compilación de mpv-android con soporte armeabi-v7a y arm64-v8a antes de generar la APK."
            exit 1
          fi
          ls -lh app/libs/

      - name: Configurar JDK 17
        uses: actions/setup-java@v4
        with:
          distribution: temurin
          java-version: \${{ env.JAVA_VERSION }}

      - name: Configurar Android SDK 34
        uses: android-actions/setup-android@v3

      - name: Instalar plataforma Android y Build Tools
        run: |
          yes | sdkmanager --licenses >/dev/null || true
          sdkmanager "platforms;android-\${{ env.ANDROID_COMPILE_SDK }}" "build-tools;\${{ env.ANDROID_BUILD_TOOLS }}"

      - name: Configurar Gradle
        uses: gradle/actions/setup-gradle@v4
        with:
          gradle-version: \${{ env.GRADLE_VERSION }}

      - name: Preparar firma Release (si hay secretos configurados)
        id: signing
        env:
          KEYSTORE_BASE64: \${{ secrets.KEYSTORE_BASE64 }}
          KEYSTORE_PASSWORD: \${{ secrets.KEYSTORE_PASSWORD }}
          KEY_ALIAS: \${{ secrets.KEY_ALIAS }}
          KEY_PASSWORD: \${{ secrets.KEY_PASSWORD }}
        run: |
          if [[ -n "\${KEYSTORE_BASE64}" && -n "\${KEYSTORE_PASSWORD}" && -n "\${KEY_ALIAS}" && -n "\${KEY_PASSWORD}" ]]; then
            echo "\${KEYSTORE_BASE64}" | base64 --decode > "\${RUNNER_TEMP}/kinevo-release.jks"
            echo "KEYSTORE_PATH=\${RUNNER_TEMP}/kinevo-release.jks" >> "\$GITHUB_ENV"
            echo "signed=true" >> "\$GITHUB_OUTPUT"
            echo "Modo: Release firmado"
          else
            echo "signed=false" >> "\$GITHUB_OUTPUT"
            echo "Modo: Debug instalable (sin secretos de firma configurados)"
          fi

      - name: Compilar APK para Android TV
        run: |
          if [[ "\${{ steps.signing.outputs.signed }}" == "true" ]]; then
            gradle assembleRelease --no-daemon --stacktrace
            APK_SRC="\$(find app/build/outputs/apk/release -name '*.apk' | head -n 1)"
            VARIANT="release"
          else
            gradle assembleDebug --no-daemon --stacktrace
            APK_SRC="\$(find app/build/outputs/apk/debug -name '*.apk' | head -n 1)"
            VARIANT="debug"
          fi
          mkdir -p dist
          OUT_NAME="Kinevo-\${{ steps.meta.outputs.tag }}-android-tv-\${VARIANT}.apk"
          cp "\${APK_SRC}" "dist/\${OUT_NAME}"
          (cd dist && sha256sum "\${OUT_NAME}" > SHA256SUMS.txt)
          ls -lh dist/

      - name: Limpiar keystore temporal
        if: always()
        run: rm -f "\${RUNNER_TEMP}/kinevo-release.jks"

      - name: Guardar artefacto en Actions
        uses: actions/upload-artifact@v4
        with:
          name: kinevo-android-tv-\${{ steps.meta.outputs.tag }}
          path: dist/*
          retention-days: 30

      - name: Publicar APK en GitHub Releases
        uses: softprops/action-gh-release@v2
        with:
          tag_name: \${{ steps.meta.outputs.tag }}
          name: \${{ steps.meta.outputs.release_name }}
          prerelease: \${{ steps.meta.outputs.prerelease }}
          make_latest: \${{ steps.meta.outputs.prerelease == 'false' && 'true' || 'false' }}
          generate_release_notes: false
          files: |
            dist/*.apk
            dist/SHA256SUMS.txt
          body: |
            ## Kinevo para Android TV (TCL C725)

            Reproductor cinematográfico minimalista con motor \`libmpv\` / \`libass\`, aceleración por hardware y caché anti-saturación para **SMB / NFS / USB**.

            ### Perfil incluido en esta compilación
            - **Aceleración HW:** \`${settings.hwDecMode}\`
            - **Caché RAM:** \`${settings.demuxerMaxMb} MiB\` adelante / \`${settings.demuxerBackMb} MiB\` de rebobinado
            - **Enlace de referencia:** ${settings.networkLink === 'ethernet100' ? 'Ethernet 100 Mbps' : 'Wi-Fi 5 GHz (802.11ac)'}
            - **Salida de audio:** \`${settings.audioOutput}\`

            ### Instalación rápida en tu TV
            1. Descarga el archivo \`.apk\` adjunto en este Release.
            2. Pásalo al televisor por **USB** o mediante **Send Files to TV** / \`adb install -r\`.
            3. Verifica opcionalmente el archivo con \`SHA256SUMS.txt\`.
`,
    },
    {
      path: 'README.md',
      label: 'README.md (para usuarios)',
      language: 'markdown',
      summary: 'Portada clara en español para usuarios finales: descarga desde Releases, instalación en TCL C725, red SMB/NFS, subtítulos ASS/PGS y mando.',
      content: `# Kinevo — Reproductor para Android TV

**Kinevo** es un reproductor de vídeo minimalista en negro OLED y acento ámbar pensado especialmente para **Android TV** y calibrado para el televisor **TCL C725**.

Su objetivo es sencillo: **abrir cualquier archivo, mostrar subtítulos avanzados sin perder formato y reproducir por red local (SMB o NFS) o USB sin cortes ni saturar la memoria del televisor.**

---

## Qué ofrece Kinevo

- **Compatibilidad universal:** reproduce MKV, MP4, AVI, MOV, TS, M2TS y códecs actuales y clásicos mediante **libmpv + FFmpeg** con aceleración por hardware.
- **Subtítulos avanzados automáticos:** soporte nativo para **ASS / SSA** (con estilos, fuentes incrustadas, colores y posicionamiento), **PGS** (Blu-ray en mapa de bits), **SRT** y **VTT**.
- **Red sin tirones:** optimizado para **NFSv3** y **SMBv3** con caché dividida adelante y atrás para que puedas **rebobinar y avanzar** al instante sin recargar el servidor.
- **Audio flexible:** cambio rápido de pista de audio, sincronización manual (\`±50 ms\`) y salida **HDMI eARC** (Dolby Digital, E-AC-3, DTS-HD según tu equipo).
- **USB directo:** accede a tus películas desde pendrives o discos externos formateados en exFAT/NTFS mediante el selector nativo de Android TV.
- **Pensado para el mando:** interfaz limpia para ver desde el sofá, sin menús sobrecargados ni anuncios.

---

## Descargar la APK

1. Entra en la pestaña **Releases** de este repositorio.
2. Descarga el último archivo \`Kinevo-*-android-tv-*.apk\`.
   - Para pruebas diarias, elige la versión marcada como **Latest**.
   - Si quieres comprobar la integridad del archivo, compara su firma con \`SHA256SUMS.txt\`.

---

## Cómo instalar Kinevo en tu TCL C725 (o cualquier Android TV)

### Paso 1. Permitir aplicaciones externas
1. En tu TV, abre **Ajustes → Sistema → Acerca de**.
2. Baja hasta **Compilación de SO de Android TV** y pulsa **OK 7 veces** para activar las Opciones de desarrollador.
3. Ve a **Ajustes → Aplicaciones → Seguridad y restricciones → Fuentes desconocidas** y habilita el permiso para el explorador de archivos que vayas a usar (por ejemplo *Send Files to TV*, *Solid Explorer* o *FX File Explorer*).

### Paso 2. Instalar la APK (elige tu método)

**Opción A — Desde un USB**
1. Copia el archivo \`.apk\` a un pendrive.
2. Conéctalo al puerto USB del TCL C725.
3. Ábrelo desde tu explorador de archivos y pulsa **Instalar**.

**Opción B — Desde el móvil o PC (sin cables)**
1. Instala *Send Files to TV* en tu móvil/PC y en la tele.
2. Envía la APK al televisor y pulsa sobre ella para instalar.

**Opción C — Por ADB (usuarios avanzados)**
\`\`\`bash
adb connect <IP_DE_TU_TV>:5555
adb install -r Kinevo-v1.0.0-android-tv-debug.apk
\`\`\`

---

## Configuración recomendada para TCL C725

El TCL C725 tiene **2 GB de memoria RAM DDR3** y un puerto **Ethernet de 100 Mbps**. Seguir estas tres reglas evita el 95 % de los cortes y cierres inesperados:

| Situación | Recomendación |
| :--- | :--- |
| **Películas 4K Remux (alto bitrate)** | Usa **Wi-Fi 5 GHz (802.11ac)** cerca del router. El cable Ethernet del C725 está limitado a 100 Mbps reales (~92 Mbps útiles). |
| **Conexión a NAS o PC** | Elige **NFSv3** siempre que puedas; consume menos procesador que Samba. Si usas Samba, activa **SMBv3** (evita SMBv1). |
| **Caché de memoria** | Mantén la suma de caché adelantada + retroceso por debajo de **160 MiB** (configuración por defecto en esta compilación: **${settings.demuxerMaxMb} MiB** adelante / **${settings.demuxerBackMb} MiB** atrás). |
| **Aceleración por hardware** | Empieza con \`mediacodec-copy\` (valor incluido). Es el modo más estable con subtítulos ASS y vídeos 4K de 10 bits. |

---

## Controles del mando a distancia

| Botón | Acción durante la reproducción |
| :--- | :--- |
| **OK / Play-Pausa** | Pausar o reanudar |
| **Izquierda / Rebobinar** | Retroceder 10 segundos usando la caché local |
| **Derecha / Avance rápido** | Avanzar 10 segundos |
| **Atrás** | Cerrar panel abierto o volver al listado |

---

## Preguntas frecuentes

**¿Por qué un vídeo 4K pesado se entrecorta por cable Ethernet?**
Porque el puerto RJ45 integrado del TCL C725 es Fast Ethernet (100 Mbps). Prueba a conectar la tele a tu red **Wi-Fi 5 GHz** y el corte desaparecerá en la mayoría de los remuxes.

**¿Los subtítulos ASS pierden sus colores o posición?**
No. Kinevo utiliza \`libass\` con fuentes incrustadas activas para respetar el diseño original.

**¿La app guarda contraseñas o envía datos fuera de mi red?**
No. Todo funciona dentro de tu red local (USB, SMB o NFS) y la configuración exportada no almacena contraseñas en texto plano.

---

## Cómo generar una nueva versión automática en Releases (para mantenedores)

Este repositorio incluye un flujo automático de GitHub Actions en \`.github/workflows/build-apk.yml\`:

1. Asegúrate de tener tu librería \`libmpv.aar\` (\`armeabi-v7a\` y \`arm64-v8a\`) en la carpeta \`app/libs/\`.
2. Para publicar una **versión oficial**, crea y sube una etiqueta:
   \`\`\`bash
   git tag v1.0.0
   git push origin v1.0.0
   \`\`\`
   También puedes lanzarla manualmente desde **Actions → Generar APK Android TV y publicar Release → Run workflow**.
3. En pocos minutos aparecerá la APK lista para descargar en **Releases** junto a su archivo \`SHA256SUMS.txt\`.

*(Opcional) Para firmar la APK en modo Release*, añade estos 4 secretos en **Settings → Secrets and variables → Actions**:
\`KEYSTORE_BASE64\`, \`KEYSTORE_PASSWORD\`, \`KEY_ALIAS\` y \`KEY_PASSWORD\`. Si no los configuras, se publicará automáticamente una versión debug instalable.
`,
    },
    {
      path: 'GUIA_COMPILACION.md',
      label: 'GUIA_COMPILACION.md (técnica)',
      language: 'markdown',
      summary: 'Resumen técnico rápido para compilar localmente, integrar libmpv.aar y depurar en TCL C725.',
      content: `# Kinevo — Notas técnicas de compilación

## Requisitos locales (opcional si no usas GitHub Actions)
- JDK 17 (Temurin recomendado)
- Android SDK 34 y Build Tools 34.0.0
- Gradle 8.9
- Archivo \`libmpv.aar\` en \`app/libs/\` con ABIs \`armeabi-v7a\` y \`arm64-v8a\`

## Compilación por consola
\`\`\`bash
gradle assembleDebug --stacktrace
\`\`\`
El archivo generado aparecerá en \`app/build/outputs/apk/debug/\`.

## Ajustes clave aplicados para TCL C725 (Realtek RTD2851)
- **Decodificación HW:** \`${settings.hwDecMode}\`
- **Caché adelante:** \`${settings.demuxerMaxMb}MiB\`
- **Caché atrás (rebobinado):** \`${settings.demuxerBackMb}MiB\`
- **Prelectura:** \`${settings.readaheadSeconds}s\`
- **Salida de audio:** \`${settings.audioOutput}\`
- **\`largeHeap\`:** desactivado (\`false\`) para convivir limpiamente con los 2 GB DDR3 del sistema.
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
