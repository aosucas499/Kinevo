import JSZip from 'jszip';
import { MediaSource, PlayerSettings } from '../types/kinevo';

export interface GeneratedProjectFile {
  path: string;
  label: string;
  language: 'kotlin' | 'xml' | 'ini' | 'yaml' | 'markdown' | 'properties';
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
vo=gpu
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
      path: '.github/workflows/build-apk.yml',
      label: 'build-apk.yml (Auto Releases)',
      language: 'yaml',
      summary: 'Compila automáticamente la APK Android TV usando libmpv desde Maven Central y la publica en GitHub Releases.',
      content: `name: Generar APK Android TV y publicar Release

on:
  push:
    branches: [ main ]
    tags:
      - 'v*'
  workflow_dispatch:
    inputs:
      version_tag:
        description: 'Etiqueta del Release (ej. v1.0.0). Vacío = "latest".'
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
      - name: Descargar repositorio
        uses: actions/checkout@v4

      - name: Determinar etiqueta y tipo de Release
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
            RELEASE_NAME="Kinevo Android TV (build \${SHORT_SHA})"
          fi
          echo "tag=\${TAG}" >> "\$GITHUB_OUTPUT"
          echo "prerelease=\${PRERELEASE}" >> "\$GITHUB_OUTPUT"
          echo "release_name=\${RELEASE_NAME}" >> "\$GITHUB_OUTPUT"

      - name: Configurar JDK 17
        uses: actions/setup-java@v5
        with:
          distribution: temurin
          java-version: \${{ env.JAVA_VERSION }}

      - name: Configurar Android SDK preinstalado y licencias
        shell: bash
        run: |
          SDK_DIR="\${ANDROID_HOME:-/usr/local/lib/android/sdk}"
          echo "ANDROID_HOME=\${SDK_DIR}" >> "\$GITHUB_ENV"
          echo "ANDROID_SDK_ROOT=\${SDK_DIR}" >> "\$GITHUB_ENV"
          SDKMANAGER="\${SDK_DIR}/cmdline-tools/latest/bin/sdkmanager"
          if [[ ! -x "\${SDKMANAGER}" ]]; then
            SDKMANAGER="\$(command -v sdkmanager)"
          fi
          set +o pipefail
          yes | "\${SDKMANAGER}" --licenses >/dev/null 2>&1 || true
          set -o pipefail
          "\${SDKMANAGER}" "platforms;android-\${{ env.ANDROID_COMPILE_SDK }}" "build-tools;\${{ env.ANDROID_BUILD_TOOLS }}"

      - name: Configurar Gradle
        uses: gradle/actions/setup-gradle@v4
        with:
          gradle-version: \${{ env.GRADLE_VERSION }}

      - name: Preparar firma Release (opcional vía Secrets)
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
            echo "Modo: APK Release firmada"
          else
            echo "signed=false" >> "\$GITHUB_OUTPUT"
            echo "Modo: APK Debug instalable (sin secretos de firma)"
          fi

      - name: Compilar APK Android TV (libmpv desde Maven Central)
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

            Compilación automática con motor \`dev.jdtech.mpv:libmpv:1.1.0\` (FFmpeg + \`libass\` para ASS/SSA/PGS) y caché calibrada para **2 GB DDR3 RAM**.

            ### Perfil incluido
            - **Aceleración HW:** \`${settings.hwDecMode}\`
            - **Caché RAM:** \`${settings.demuxerMaxMb} MiB\` adelante / \`${settings.demuxerBackMb} MiB\` de rebobinado
            - **Red:** ${settings.networkLink === 'ethernet100' ? 'Ethernet 100 Mbps' : 'Wi-Fi 5 GHz (802.11ac)'}
            - **Audio:** \`${settings.audioOutput}\`

            ### Instalación rápida
            1. Descarga el archivo \`.apk\` adjunto.
            2. Instálalo en tu Android TV vía **USB**, **Send Files to TV** o \`adb install -r\`.
            3. Verifica opcionalmente la integridad con \`SHA256SUMS.txt\`.
`,
    },
    {
      path: 'README.md',
      label: 'README.md (para usuarios)',
      language: 'markdown',
      summary: 'Guía clara en español para descargar la APK desde Releases, instalarla en el TCL C725 y ajustar red y subtítulos.',
      content: `# Kinevo — Reproductor para Android TV

**Kinevo** es un reproductor de vídeo minimalista en negro OLED y acento ámbar pensado especialmente para **Android TV** y calibrado para el televisor **TCL C725**.

Su objetivo es sencillo: **abrir cualquier archivo, mostrar subtítulos avanzados (ASS, SSA, PGS, SRT) sin perder formato y reproducir por red local (SMB o NFS) o USB sin cortes ni saturar la memoria del televisor.**

---

## Descargar la APK lista para instalar

1. Entra en la pestaña **Releases** de este repositorio.
2. Descarga el archivo \`Kinevo-*-android-tv-*.apk\` más reciente.
   - Usa la versión marcada como **Latest** para el día a día.
   - Si quieres verificar el archivo, comprueba su firma con \`SHA256SUMS.txt\`.

*(La APK se genera automáticamente en GitHub Actions descargando \`libmpv\` desde Maven Central — no hace falta añadir librerías manuales.)*

---

## Cómo instalar Kinevo en tu TCL C725 (o cualquier Android TV)

### Paso 1. Activar instalación de apps externas
1. Abre **Ajustes → Sistema → Acerca de**.
2. Pulsa **OK 7 veces** sobre **Compilación de SO de Android TV** para activar Opciones de desarrollador.
3. En **Ajustes → Aplicaciones → Seguridad y restricciones → Fuentes desconocidas**, autoriza tu explorador de archivos (*Solid Explorer*, *FX* o *Send Files to TV*).

### Paso 2. Instalar la APK
- **Por USB:** copia el \`.apk\` a un pendrive, conéctalo al TCL C725, ábrelo con tu explorador y pulsa **Instalar**.
- **Sin cables:** usa *Send Files to TV* desde el móvil o PC para enviar la APK al televisor.
- **Por ADB:**
  \`\`\`bash
  adb connect <IP_DE_TU_TV>:5555
  adb install -r Kinevo-latest-android-tv-debug.apk
  \`\`\`

---

## Configuración recomendada para TCL C725

El TCL C725 dispone de **2 GB de RAM DDR3** y un puerto **Ethernet de 100 Mbps**. Seguir estas recomendaciones evita cortes y cierres:

| Situación | Recomendación |
| :--- | :--- |
| **Películas 4K Remux (alto bitrate)** | Conéctate por **Wi-Fi 5 GHz (802.11ac)**. El puerto RJ45 del C725 tiene techo físico de 100 Mbps (~92 Mbps reales). |
| **Servidor NAS o PC** | Prefiere **NFSv3** (menor consumo de CPU). Si usas Samba, activa **SMBv3** y desactiva SMBv1. |
| **Caché de memoria** | Mantén la suma por debajo de **160 MiB** (configurado: **${settings.demuxerMaxMb} MiB** adelante / **${settings.demuxerBackMb} MiB** de rebobinado). |
| **Aceleración por hardware** | Usa \`mediacodec-copy\` (valor por defecto) para máxima estabilidad con ASS y 4K 10-bit. |

---

## Controles del mando

| Botón | Acción |
| :--- | :--- |
| **OK / Play-Pausa** | Pausar o reanudar |
| **Izquierda / Rebobinar** | Retroceder 10 segundos |
| **Derecha / Avance rápido** | Avanzar 10 segundos |
| **Atrás** | Volver |

---

## Publicar una nueva APK automática en Releases

El workflow \`.github/workflows/build-apk.yml\` se ejecuta automáticamente:
- En cada **push a \`main\`** (publica en el release continuo \`latest\`).
- Al subir una **etiqueta de versión**:
  \`\`\`bash
  git tag v1.0.0
  git push origin v1.0.0
  \`\`\`
- Manualmente desde **Actions → Generar APK Android TV y publicar Release → Run workflow**.

*(Opcional) Para generar una APK Release firmada*, configura los secretos \`KEYSTORE_BASE64\`, \`KEYSTORE_PASSWORD\`, \`KEY_ALIAS\` y \`KEY_PASSWORD\` en **Settings → Secrets and variables → Actions**.
`,
    },
    {
      path: 'app/src/main/assets/mpv.conf',
      label: 'mpv.conf (TCL C725)',
      language: 'ini',
      summary: 'Configuración viva del motor libmpv generada con tus límites de caché, audio eARC y subtítulos.',
      content: mpvConf,
    },
    {
      path: 'gradle.properties',
      label: 'gradle.properties',
      language: 'properties',
      summary: 'Ajustes de memoria JVM y AndroidX necesarios para compilar en GitHub Actions.',
      content: `org.gradle.jvmargs=-Xmx2048m -Dfile.encoding=UTF-8
android.useAndroidX=true
android.nonTransitiveRClass=true
kotlin.code.style=official
`,
    },
    {
      path: 'settings.gradle.kts',
      label: 'settings.gradle.kts',
      language: 'kotlin',
      summary: 'Repositorios Google y Maven Central (incluye dev.jdtech.mpv:libmpv).',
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
      summary: 'Versiones de Android Gradle Plugin y Kotlin.',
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
      summary: 'Incluye libmpv 1.1.0 desde Maven Central automáticamente, Compose TV, SMBj y firma opcional.',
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
        resources.excludes += setOf(
            "/META-INF/{AL2.0,LGPL2.1}",
            "META-INF/DEPENDENCIES",
            "META-INF/versions/9/OSGI-INF/MANIFEST.MF"
        )
    }
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2024.09.00"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.activity:activity-compose:1.9.2")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.5")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.8.1")

    // Motor universal automático desde Maven Central (FFmpeg + libass ASS/PGS + MediaCodec)
    implementation("dev.jdtech.mpv:libmpv:1.1.0")

    // Cliente SMBv2/SMBv3
    implementation("com.hierynomus:smbj:0.13.0")

    // Almacenamiento USB (Storage Access Framework)
    implementation("androidx.documentfile:documentfile:1.0.1")
}
`,
    },
    {
      path: 'app/proguard-rules.pro',
      label: 'proguard-rules.pro',
      language: 'properties',
      summary: 'Conserva las clases JNI de libmpv en compilaciones Release.',
      content: `-keep class dev.jdtech.mpv.** { *; }
-dontwarn dev.jdtech.mpv.**
-dontwarn javax.naming.**
-dontwarn org.bouncycastle.**
`,
    },
    {
      path: 'app/src/main/AndroidManifest.xml',
      label: 'AndroidManifest.xml',
      language: 'xml',
      summary: 'Leanback Android TV, soporte USB, red local y apertura de formatos de vídeo.',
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
      path: 'app/src/main/java/tv/kinevo/player/KinevoApp.kt',
      label: 'KinevoApp.kt',
      language: 'kotlin',
      summary: 'Clase Application que instala mpv.conf calibrado al iniciar.',
      content: `package tv.kinevo.player

import android.app.Application
import tv.kinevo.player.engine.KinevoMpvEngine

class KinevoApp : Application() {
    override fun onCreate() {
        super.onCreate()
        KinevoMpvEngine.installConfigIfNeeded(this)
    }
}
`,
    },
    {
      path: 'app/src/main/java/tv/kinevo/player/engine/KinevoMpvEngine.kt',
      label: 'KinevoMpvEngine.kt',
      language: 'kotlin',
      summary: 'Enlace real con dev.jdtech.mpv.MPVLib ajustado para Realtek RTD2851 (TCL C725).',
      content: `package tv.kinevo.player.engine

import android.content.Context
import android.view.Surface
import dev.jdtech.mpv.MPVLib
import java.io.File

object KinevoMpvEngine {

    const val DEMUXER_MAX_BYTES = "${settings.demuxerMaxMb}MiB"
    const val DEMUXER_BACK_BYTES = "${settings.demuxerBackMb}MiB"
    const val READAHEAD_SECONDS = "${settings.readaheadSeconds}"
    const val HWDEC_MODE = "${settings.hwDecMode}"

    private var initialized = false

    fun installConfigIfNeeded(context: Context): File {
        val confDir = File(context.filesDir, "mpv").apply { mkdirs() }
        val confFile = File(confDir, "mpv.conf")
        context.assets.open("mpv.conf").use { input ->
            confFile.outputStream().use { output -> input.copyTo(output) }
        }
        return confFile
    }

    fun init(context: Context) {
        if (initialized) return
        val confDir = installConfigIfNeeded(context).parentFile?.absolutePath ?: context.filesDir.absolutePath
        MPVLib.create(context.applicationContext)
        MPVLib.setOptionString("config", "yes")
        MPVLib.setOptionString("config-dir", confDir)
        MPVLib.setOptionString("hwdec", HWDEC_MODE)
        MPVLib.setOptionString("demuxer-max-bytes", DEMUXER_MAX_BYTES)
        MPVLib.setOptionString("demuxer-max-back-bytes", DEMUXER_BACK_BYTES)
        MPVLib.setOptionString("demuxer-readahead-secs", READAHEAD_SECONDS)
        MPVLib.setOptionString("cache", "yes")
        MPVLib.setOptionString("sub-ass", "yes")
        MPVLib.setOptionString("sub-auto", "${settings.autoLoadExternalSubs ? 'fuzzy' : 'no'}")
        MPVLib.setOptionString("sub-scale", "${(settings.subtitleScale / 100).toFixed(2)}")
        MPVLib.setOptionString("slang", "${settings.preferredSubLang},es,spa,eng")
        MPVLib.setOptionString("alang", "${settings.preferredAudioLang},spa,es,eng")
        MPVLib.init()
        initialized = true
    }

    fun attachSurface(surface: Surface) {
        if (initialized) MPVLib.attachSurface(surface)
    }

    fun detachSurface() {
        if (initialized) MPVLib.detachSurface()
    }

    fun loadFile(uri: String) {
        if (initialized) MPVLib.command(arrayOf("loadfile", uri))
    }

    fun togglePause() {
        if (initialized) MPVLib.command(arrayOf("cycle", "pause"))
    }

    fun seekBy(seconds: Int) {
        if (initialized) MPVLib.command(arrayOf("seek", seconds.toString(), "relative+keyframes"))
    }

    fun release() {
        if (!initialized) return
        runCatching { MPVLib.destroy() }
        initialized = false
    }
}
`,
    },
    {
      path: 'app/src/main/java/tv/kinevo/player/network/NetworkSourceRepository.kt',
      label: 'NetworkSourceRepository.kt',
      language: 'kotlin',
      summary: 'Fuentes SMB/NFS/USB exportadas sin contraseñas.',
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

object NetworkSourceRepository {
    val defaultSources: List<MediaSourceConfig> = listOf(
${safeSourcesKt}
    )

    fun buildPlaybackUri(source: MediaSourceConfig, relativePath: String): String {
        val cleanPath = relativePath.trimStart('/')
        return when (source.protocol) {
            SourceProtocol.NFS -> "nfs://\${source.host}\${source.sharePath}/\$cleanPath"
            SourceProtocol.SMB -> "smb://\${source.host}/\${source.sharePath.trimStart('/')}/\$cleanPath"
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
      summary: 'Pantalla OLED cinematográfica para TV con SurfaceView conectado a MPVLib, selector de archivos y mando D-Pad.',
      content: `package tv.kinevo.player

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.KeyEvent
import android.view.SurfaceHolder
import android.view.SurfaceView
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import tv.kinevo.player.engine.KinevoMpvEngine

class MainActivity : ComponentActivity(), SurfaceHolder.Callback {

    private var isPlayingVideo by mutableStateOf(false)
    private var pendingUri: String? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        KinevoMpvEngine.init(this)
        handleIncomingIntent(intent)

        setContent {
            val openVideoLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.OpenDocument()
            ) { uri: Uri? ->
                uri?.let {
                    runCatching {
                        contentResolver.takePersistableUriPermission(
                            it,
                            Intent.FLAG_GRANT_READ_URI_PERMISSION
                        )
                    }
                    playUri(it.toString())
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0xFF050507))
            ) {
                AndroidView(
                    modifier = Modifier.fillMaxSize(),
                    factory = { ctx ->
                        SurfaceView(ctx).apply {
                            holder.addCallback(this@MainActivity)
                        }
                    }
                )

                if (!isPlayingVideo) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 48.dp),
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.Start
                    ) {
                        Text(
                            text = "Kinevo",
                            color = Color(0xFFF59E0B),
                            fontSize = 42.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(Modifier.height(10.dp))
                        Text(
                            text = "Perfil TCL C725 · ${settings.hwDecMode} · Caché ${settings.demuxerMaxMb} / -${settings.demuxerBackMb} MiB",
                            color = Color(0xFFA1A1AA),
                            fontSize = 15.sp
                        )
                        Spacer(Modifier.height(28.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                            Button(
                                onClick = {
                                    openVideoLauncher.launch(arrayOf("video/*", "application/x-matroska"))
                                },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = Color(0xFFF59E0B),
                                    contentColor = Color(0xFF09090B)
                                )
                            ) {
                                Text("Abrir vídeo USB / Local", fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIncomingIntent(intent)
    }

    private fun handleIncomingIntent(intent: Intent?) {
        val uri = intent?.data ?: return
        playUri(uri.toString())
    }

    private fun playUri(uri: String) {
        pendingUri = uri
        isPlayingVideo = true
        KinevoMpvEngine.loadFile(uri)
    }

    override fun surfaceCreated(holder: SurfaceHolder) {
        KinevoMpvEngine.attachSurface(holder.surface)
        pendingUri?.let { KinevoMpvEngine.loadFile(it) }
    }

    override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) = Unit

    override fun surfaceDestroyed(holder: SurfaceHolder) {
        KinevoMpvEngine.detachSurface()
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        if (!isPlayingVideo) return super.onKeyDown(keyCode, event)
        return when (keyCode) {
            KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_MEDIA_REWIND -> {
                KinevoMpvEngine.seekBy(-10)
                true
            }
            KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> {
                KinevoMpvEngine.seekBy(10)
                true
            }
            KeyEvent.KEYCODE_DPAD_CENTER,
            KeyEvent.KEYCODE_ENTER,
            KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE -> {
                KinevoMpvEngine.togglePause()
                true
            }
            KeyEvent.KEYCODE_BACK -> {
                isPlayingVideo = false
                true
            }
            else -> super.onKeyDown(keyCode, event)
        }
    }

    override fun onDestroy() {
        KinevoMpvEngine.release()
        super.onDestroy()
    }
}
`,
    },
    {
      path: 'app/src/main/res/values/colors.xml',
      label: 'res/values/colors.xml',
      language: 'xml',
      summary: 'Paleta OLED negra y ámbar nativa para el tema e icono.',
      content: `<?xml version="1.0" encoding="utf-8"?>
<resources>
    <color name="kinevo_bg">#050507</color>
    <color name="kinevo_amber">#F59E0B</color>
</resources>
`,
    },
    {
      path: 'app/src/main/res/values/styles.xml',
      label: 'res/values/styles.xml',
      language: 'xml',
      summary: 'Tema pantalla completa sin barra de título para Android TV.',
      content: `<?xml version="1.0" encoding="utf-8"?>
<resources>
    <style name="Theme.Kinevo" parent="android:Theme.DeviceDefault.NoActionBar">
        <item name="android:windowBackground">@color/kinevo_bg</item>
        <item name="android:colorBackground">@color/kinevo_bg</item>
    </style>
</resources>
`,
    },
    {
      path: 'app/src/main/res/drawable/kinevo_banner.xml',
      label: 'res/drawable/kinevo_banner.xml',
      language: 'xml',
      summary: 'Banner Leanback 320×180 para la pantalla principal de Android TV.',
      content: `<?xml version="1.0" encoding="utf-8"?>
<vector xmlns:android="http://schemas.android.com/apk/res/android"
    android:width="320dp"
    android:height="180dp"
    android:viewportWidth="320"
    android:viewportHeight="180">
    <path android:fillColor="#050507" android:pathData="M0,0h320v180h-320z" />
    <path android:fillColor="#F59E0B" android:pathData="M142,58 L194,90 L142,122 Z" />
    <path android:fillColor="#27272A" android:pathData="M24,154h272v2h-272z" />
</vector>
`,
    },
    {
      path: 'app/src/main/res/drawable/ic_launcher_foreground.xml',
      label: 'res/drawable/ic_launcher_foreground.xml',
      language: 'xml',
      summary: 'Icono adaptable de Kinevo en ámbar.',
      content: `<?xml version="1.0" encoding="utf-8"?>
<vector xmlns:android="http://schemas.android.com/apk/res/android"
    android:width="108dp"
    android:height="108dp"
    android:viewportWidth="108"
    android:viewportHeight="108">
    <path android:fillColor="#F59E0B" android:pathData="M42,32 L76,54 L42,76 Z" />
</vector>
`,
    },
    {
      path: 'app/src/main/res/mipmap-anydpi-v26/ic_launcher.xml',
      label: 'res/mipmap-anydpi-v26/ic_launcher.xml',
      language: 'xml',
      summary: 'Definición de icono adaptativo Android TV.',
      content: `<?xml version="1.0" encoding="utf-8"?>
<adaptive-icon xmlns:android="http://schemas.android.com/apk/res/android">
    <background android:drawable="@color/kinevo_bg" />
    <foreground android:drawable="@drawable/ic_launcher_foreground" />
</adaptive-icon>
`,
    },
    {
      path: 'GUIA_COMPILACION.md',
      label: 'GUIA_COMPILACION.md (técnica)',
      language: 'markdown',
      summary: 'Notas técnicas para compilar localmente con Gradle 8.9 y JDK 17.',
      content: `# Kinevo — Notas técnicas de compilación

## Compilación automática en la nube (recomendada)
GitHub Actions descarga \`dev.jdtech.mpv:libmpv:1.1.0\` directamente desde **Maven Central**, compila la APK Android TV y la publica en **Releases** con \`SHA256SUMS.txt\`.

## Compilación local (opcional)
- JDK 17 (Temurin)
- Android SDK 34 + Build Tools 34.0.0
- Gradle 8.9

\`\`\`bash
gradle assembleDebug --stacktrace
\`\`\`

## Ajustes clave para TCL C725 (Realtek RTD2851)
- **Decodificación HW:** \`${settings.hwDecMode}\`
- **Caché adelante:** \`${settings.demuxerMaxMb}MiB\`
- **Caché atrás:** \`${settings.demuxerBackMb}MiB\`
- **Prelectura:** \`${settings.readaheadSeconds}s\`
- **Audio:** \`${settings.audioOutput}\`
- **\`largeHeap\`:** \`false\` (protege los 2 GB DDR3 del televisor).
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
