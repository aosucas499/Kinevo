import JSZip from 'jszip';
import { MediaSource, PlayerSettings } from '../types/kinevo';

export interface GeneratedProjectFile {
  path: string;
  label: string;
  language: 'kotlin' | 'xml' | 'ini' | 'yaml' | 'markdown' | 'properties';
  summary: string;
  content: string;
}

const rawAndroidFiles = import.meta.glob('/android-tv/**/*', {
  query: '?raw',
  import: 'default',
  eager: true,
}) as Record<string, string>;

const rawWorkflow = import.meta.glob('/.github/workflows/build-apk.yml', {
  query: '?raw',
  import: 'default',
  eager: true,
}) as Record<string, string>;

const rawReadme = import.meta.glob('/README.md', {
  query: '?raw',
  import: 'default',
  eager: true,
}) as Record<string, string>;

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

# Tolerancia de red SMB / NFS (vía proxy HTTP local 127.0.0.1 con Range)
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

function detectLanguage(path: string): GeneratedProjectFile['language'] {
  if (path.endsWith('.kt') || path.endsWith('.kts')) return 'kotlin';
  if (path.endsWith('.xml')) return 'xml';
  if (path.endsWith('.yml') || path.endsWith('.yaml')) return 'yaml';
  if (path.endsWith('.md')) return 'markdown';
  if (path.endsWith('.conf') || path.endsWith('.ini')) return 'ini';
  return 'properties';
}

function summarizeFile(relPath: string): string {
  const summaries: Record<string, string> = {
    'LocalRangeProxy.kt': 'Proxy HTTP/1.1 local (127.0.0.1) con Range/206 para reproducir y rebobinar SMB/NFS sin copiar archivos.',
    'SmbBrowserClient.kt': 'Explorador y lector SMBv2/v3 directo mediante smbj por offset de bytes.',
    'NfsBrowserClient.kt': 'Explorador y lector NFSv3 directo (RFC 1813) mediante com.emc.ecs:nfs-client.',
    'UsbBrowserClient.kt': 'Detección y lectura directa de discos USB en /storage/* sin selector externo.',
    'LanScanner.kt': 'Escáner paralelo de red local (/24) para detectar puertos 445 (SMB) y 2049 (NFS).',
    'KinevoStore.kt': 'Persistencia local en el TV: favoritos SMB/NFS, última carpeta y minuto de reanudación.',
    'NetworkModels.kt': 'Modelos, formatos soportados y detección automática de subtítulos ASS/SSA/SRT/VTT hermanos.',
    'KinevoMpvEngine.kt': 'Motor libmpv con control de pistas de audio/subtítulos, sub-add, retardo y progreso.',
    'KinevoScreens.kt': 'Pantallas Jetpack Compose OLED + ámbar con foco D-Pad para mando TV.',
    'MainActivity.kt': 'Flujo completo de Inicio, Escáner LAN, Alta Servidor, Explorador y Reproductor con OSD.',
    'AndroidManifest.xml': 'Leanback Android TV y permiso MANAGE_EXTERNAL_STORAGE para lectura USB directa.',
    'build.gradle.kts': 'Dependencias libmpv 0.4.1, smbj, nfs-client, Compose y firma opcional.',
    'proguard-rules.pro': 'Reglas de conservación JNI/R8 para libmpv, smbj y nfs-client.',
    'mpv.conf': 'Configuración viva del motor libmpv sincronizada con tus ajustes de caché y audio.',
    'build-apk.yml': 'GitHub Actions que compila /android-tv y publica la APK automáticamente en Releases.',
    'README.md': 'Guía clara para usuarios finales: descarga desde Releases, instalación y explorador interno.',
  };
  const name = relPath.split('/').pop() || relPath;
  return summaries[name] || 'Archivo fuente del proyecto Android TV Kinevo.';
}

export function generateAndroidTvProject(
  settings: PlayerSettings,
  _sources: MediaSource[],
): GeneratedProjectFile[] {
  const mpvConf = buildMpvConf(settings);
  const files: GeneratedProjectFile[] = [];

  const workflowContent = Object.values(rawWorkflow)[0];
  if (workflowContent) {
    files.push({
      path: '.github/workflows/build-apk.yml',
      label: 'build-apk.yml (Auto Releases)',
      language: 'yaml',
      summary: summarizeFile('build-apk.yml'),
      content: workflowContent,
    });
  }

  const readmeContent = Object.values(rawReadme)[0];
  if (readmeContent) {
    files.push({
      path: 'README.md',
      label: 'README.md (para usuarios)',
      language: 'markdown',
      summary: summarizeFile('README.md'),
      content: readmeContent,
    });
  }

  const priorityOrder = [
    'LocalRangeProxy.kt',
    'SmbBrowserClient.kt',
    'NfsBrowserClient.kt',
    'UsbBrowserClient.kt',
    'LanScanner.kt',
    'KinevoStore.kt',
    'KinevoScreens.kt',
    'MainActivity.kt',
    'KinevoMpvEngine.kt',
    'mpv.conf',
    'AndroidManifest.xml',
  ];

  const entries = Object.entries(rawAndroidFiles)
    .map(([fullPath, rawContent]) => {
      const relPath = fullPath.replace(/^\/android-tv\//, '');
      const fileName = relPath.split('/').pop() || relPath;
      const content = fileName === 'mpv.conf' ? mpvConf : rawContent;
      return {
        path: relPath,
        label: fileName,
        language: detectLanguage(relPath),
        summary: summarizeFile(relPath),
        content,
      };
    })
    .sort((a, b) => {
      const ia = priorityOrder.indexOf(a.label);
      const ib = priorityOrder.indexOf(b.label);
      if (ia !== -1 && ib !== -1) return ia - ib;
      if (ia !== -1) return -1;
      if (ib !== -1) return 1;
      return a.path.localeCompare(b.path);
    });

  files.push(...entries);
  return files;
}

export async function downloadAndroidTvZip(
  settings: PlayerSettings,
  sources: MediaSource[],
): Promise<void> {
  const zip = new JSZip();
  const files = generateAndroidTvProject(settings, sources);

  for (const file of files) {
    if (file.path === '.github/workflows/build-apk.yml' || file.path === 'README.md') {
      zip.file(file.path, file.content);
    } else {
      zip.file(`android-tv/${file.path}`, file.content);
    }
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
