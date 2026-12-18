import { BufferPresetId, DemoItem, MediaSource, PlayerSettings, TclHealthEvaluation } from '../types/kinevo';

export const KINEVO_IMAGES = {
  hero: '/src/assets/images/kinevo_hero_cinema_1797625623654.jpg',
  horizon: '/src/assets/images/kinevo_demo_horizon_1797625624095.jpg',
  nocturne: '/src/assets/images/kinevo_demo_nocturne_1797625623999.jpg',
  alpine: '/src/assets/images/kinevo_demo_alpine_1797625626068.jpg',
};

export const DEFAULT_SETTINGS: PlayerSettings = {
  networkLink: 'wifi5',
  targetBitrateMbps: 58,
  demuxerMaxMb: 108,
  demuxerBackMb: 44,
  readaheadSeconds: 18,
  autoReconnect: true,
  preferredProtocol: 'NFS',
  hwDecMode: 'mediacodec-copy',
  matchFrameRate: true,
  hdrMode: 'auto',
  audioOutput: 'earc-passthrough',
  passthroughAC3: true,
  passthroughEAC3: true,
  passthroughDTSHD: true,
  passthroughTrueHD: false,
  audioDelayMs: 0,
  subtitleScale: 100,
  subtitleMarginPct: 7,
  subtitleDelayMs: 0,
  preferredSubLang: 'spa',
  preferredAudioLang: 'eng',
  autoLoadExternalSubs: true,
  overrideAssFonts: false,
};

export const BUFFER_PRESETS: Array<{
  id: BufferPresetId;
  label: string;
  description: string;
  patch: Partial<PlayerSettings>;
}> = [
  {
    id: 'balanced1080',
    label: 'Equilibrado 1080p',
    description: 'Ideal para series y películas MKV de hasta 25 Mbps por SMB o NFS.',
    patch: {
      targetBitrateMbps: 18,
      demuxerMaxMb: 72,
      demuxerBackMb: 32,
      readaheadSeconds: 20,
      hwDecMode: 'mediacodec-copy',
    },
  },
  {
    id: 'remux4kWifi',
    label: '4K Remux Wi-Fi 5',
    description: 'Optimizado para alto bitrate en Wi-Fi 5 GHz sin activar el límite de RAM.',
    patch: {
      networkLink: 'wifi5',
      preferredProtocol: 'NFS',
      targetBitrateMbps: 72,
      demuxerMaxMb: 112,
      demuxerBackMb: 48,
      readaheadSeconds: 16,
      hwDecMode: 'mediacodec-copy',
    },
  },
  {
    id: 'ethernetSafe',
    label: 'Ethernet 100 Seguro',
    description: 'Evita microcortes en el puerto RJ45 de 100 Mbps del TCL C725.',
    patch: {
      networkLink: 'ethernet100',
      preferredProtocol: 'NFS',
      targetBitrateMbps: 55,
      demuxerMaxMb: 96,
      demuxerBackMb: 40,
      readaheadSeconds: 24,
      hwDecMode: 'mediacodec-copy',
    },
  },
  {
    id: 'usbDirect',
    label: 'USB 3.0 Local',
    description: 'Caché ligera para disco o pendrive USB con rebobinado inmediato.',
    patch: {
      targetBitrateMbps: 85,
      demuxerMaxMb: 64,
      demuxerBackMb: 32,
      readaheadSeconds: 8,
      hwDecMode: 'mediacodec',
    },
  },
];

export const DEFAULT_SOURCES: MediaSource[] = [
  {
    id: 'src-nas-nfs',
    name: 'NAS Salón — Películas 4K',
    protocol: 'NFS',
    protocolVersion: 'NFSv3',
    host: '192.168.1.40',
    sharePath: '/volume1/cine_uhd',
    port: 2049,
    username: 'solo_lectura',
    notes: 'Menor sobrecarga de CPU en el Realtek RTD2851 para remuxes pesados.',
    lastChecked: 'Perfil sugerido',
  },
  {
    id: 'src-nas-smb',
    name: 'Servidor PC — Series y Anime',
    protocol: 'SMB',
    protocolVersion: 'SMBv3',
    host: '192.168.1.22',
    sharePath: 'Media/Series',
    port: 445,
    username: 'kinevo_tv',
    notes: 'Recomendado con firma SMBv3 para evitar los cuellos de botella de SMBv1.',
    lastChecked: 'Perfil sugerido',
  },
  {
    id: 'src-usb-main',
    name: 'SSD Externo USB',
    protocol: 'USB',
    protocolVersion: 'SAF / exFAT',
    host: 'Local',
    sharePath: '/storage/USB-CINE/Peliculas',
    port: 0,
    username: 'local',
    notes: 'Acceso directo por Storage Access Framework para discos exFAT/NTFS.',
    lastChecked: 'Listo en Android TV',
  },
];

export const DEMO_ITEMS: DemoItem[] = [
  {
    id: 'demo-horizon',
    title: 'Horizonte de Basalto',
    subtitle: 'Prueba ASS avanzada con estilos, cursivas y posición en pantalla',
    image: KINEVO_IMAGES.horizon,
    durationSec: 184,
    videoSpec: '4K HEVC 10-bit · 23.976 fps · HDR10',
    audioSpec: 'DTS-HD MA 7.1 · Español / Inglés',
    bitrateMbps: 64,
    recommendedSource: 'NAS Salón (NFSv3)',
    defaultSubtitleFormat: 'ASS',
    audioTracks: [
      { id: 'es-eac3', label: 'Español (E-AC-3 5.1)', language: 'spa', codec: 'EAC3', channels: '5.1', bitrateKbps: 640 },
      { id: 'en-dtshd', label: 'English (DTS-HD MA 7.1)', language: 'eng', codec: 'DTS-HD', channels: '7.1', bitrateKbps: 3840 },
      { id: 'en-ac3', label: 'English (AC-3 Comentarios)', language: 'eng', codec: 'AC3', channels: '2.0', bitrateKbps: 192 },
    ],
    cues: [
      {
        id: 'h1',
        start: 0,
        end: 5,
        text: 'SECTOR NORTE · LATITUD 64°18′N',
        format: 'ASS',
        styleName: 'Sign',
        alignment: 8,
        color: '#FBBF24',
        bold: true,
        fontSize: 18,
      },
      {
        id: 'h2',
        start: 1,
        end: 6.5,
        text: 'Si perdemos la señal antes del ocaso, mantén la ruta junto al agua.',
        format: 'ASS',
        styleName: 'Default',
        alignment: 2,
        color: '#F9FAFB',
      },
      {
        id: 'h3',
        start: 6.8,
        end: 13,
        text: 'La caché local ya retiene dieciocho segundos por delante.\nNo habrá saltos al rebobinar.',
        format: 'ASS',
        styleName: 'Default',
        alignment: 2,
        color: '#F9FAFB',
        italic: true,
      },
      {
        id: 'h4',
        start: 13.5,
        end: 20,
        text: '[Nota de doblaje · ASS con posicionamiento libre]',
        format: 'ASS',
        styleName: 'TopNote',
        alignment: 7,
        color: '#FDE68A',
        fontSize: 15,
      },
      {
        id: 'h5',
        start: 13.5,
        end: 21,
        text: 'Conecta el audio por eARC y deja que el decodificador haga el trabajo.',
        format: 'ASS',
        styleName: 'Default',
        alignment: 2,
        color: '#FFFFFF',
      },
    ],
  },
  {
    id: 'demo-nocturne',
    title: 'Lluvia de Medianoche',
    subtitle: 'Prueba PGS bitmap estilo Blu-ray con alto contraste OLED',
    image: KINEVO_IMAGES.nocturne,
    durationSec: 210,
    videoSpec: '4K Dolby Vision P8 · 24 fps · Remux',
    audioSpec: 'TrueHD Atmos / E-AC-3 5.1',
    bitrateMbps: 76,
    recommendedSource: 'Wi-Fi 5 GHz (NFSv3)',
    defaultSubtitleFormat: 'PGS',
    audioTracks: [
      { id: 'es-ac3', label: 'Español (AC-3 5.1)', language: 'spa', codec: 'AC3', channels: '5.1', bitrateKbps: 640 },
      { id: 'ja-atmos', label: '日本語 (TrueHD 7.1 Atmos)', language: 'jpn', codec: 'TrueHD', channels: '7.1', bitrateKbps: 4200 },
    ],
    cues: [
      {
        id: 'n1',
        start: 0,
        end: 6.5,
        text: 'PGS renderizado como mapa de bits sobre negro absoluto.\nSin cajas opacas ni pérdida de nitidez.',
        format: 'PGS',
        alignment: 2,
      },
      {
        id: 'n2',
        start: 7,
        end: 13.5,
        text: '— ¿Seguro que el puerto Ethernet aguanta este remux?\n— Mejor cambia a Wi-Fi de 5 GHz.',
        format: 'PGS',
        alignment: 2,
      },
      {
        id: 'n3',
        start: 14,
        end: 21,
        text: 'Rebobinar treinta segundos no debería recargar toda la red.',
        format: 'PGS',
        alignment: 2,
      },
    ],
  },
  {
    id: 'demo-alpine',
    title: 'Arista de Escarcha',
    subtitle: 'Prueba SRT limpia con sincronización de retardo y escala TV',
    image: KINEVO_IMAGES.alpine,
    durationSec: 155,
    videoSpec: '4K AV1 10-bit · 59.94 fps · HLG',
    audioSpec: 'E-AC-3 JOC 5.1 · PCM 2.0',
    bitrateMbps: 34,
    recommendedSource: 'Ethernet 100 o SMBv3',
    defaultSubtitleFormat: 'SRT',
    audioTracks: [
      { id: 'es-eac3', label: 'Español (E-AC-3 5.1)', language: 'spa', codec: 'EAC3', channels: '5.1', bitrateKbps: 768 },
      { id: 'en-pcm', label: 'English (FLAC 5.1)', language: 'eng', codec: 'FLAC', channels: '5.1', bitrateKbps: 2400 },
    ],
    cues: [
      {
        id: 'a1',
        start: 0,
        end: 6,
        text: 'A cuatro mil metros de altitud, el aire no deja margen al error.',
        format: 'SRT',
        alignment: 2,
      },
      {
        id: 'a2',
        start: 6.5,
        end: 13,
        text: 'La decodificación por hardware mantiene el vídeo fluido y silencioso.',
        format: 'SRT',
        alignment: 2,
      },
      {
        id: 'a3',
        start: 13.5,
        end: 20,
        text: 'Puedes ajustar el retardo de subtítulos en pasos de 100 ms.',
        format: 'SRT',
        alignment: 2,
      },
    ],
  },
];

export const TCL_C725_SPECS = [
  { label: 'SoC / Plataforma', value: 'Realtek RTD2851 (RT51M)' },
  { label: 'CPU / GPU', value: '4× Cortex-A55 1.3 GHz · Mali-G31 MP2' },
  { label: 'Memoria RAM', value: '2 GB DDR3 (1866 MHz)' },
  { label: 'Almacenamiento', value: '16 GB eMMC 5.0 · Android TV 11' },
  { label: 'Vídeo / HDR', value: 'HEVC, AV1, VP9, H.264 · DV, HDR10+, HLG' },
  { label: 'Red física', value: 'Ethernet 100 Mbps · Wi-Fi 5 (802.11ac)' },
  { label: 'Audio', value: 'HDMI eARC · Dolby Atmos · DTS-HD' },
];

export function evaluateTclHealth(settings: PlayerSettings): TclHealthEvaluation {
  const totalCacheMb = settings.demuxerMaxMb + settings.demuxerBackMb;
  const safeRamCapMb = 220;
  const ramBudgetRatio = Math.min(100, Math.round((totalCacheMb / safeRamCapMb) * 100));

  let ramStatus: TclHealthEvaluation['ramStatus'] = 'optimal';
  let ramMessage = 'Margen seguro para los 2 GB DDR3 del TCL C725 sin riesgo de cierre por memoria.';
  if (totalCacheMb > 180) {
    ramStatus = 'critical';
    ramMessage = 'Riesgo alto: en el TCL C725 (2 GB RAM) una caché superior a 180 MB puede provocar cierres forzados.';
  } else if (totalCacheMb > 156) {
    ramStatus = 'caution';
    ramMessage = 'Ajustado: funciona bien con apps cerradas, pero conviene vigilar remuxes con subtítulos PGS grandes.';
  }

  const linkCapMbps = settings.networkLink === 'ethernet100' ? 92 : 240;
  let networkStatus: TclHealthEvaluation['networkStatus'] = 'optimal';
  let networkMessage =
    settings.networkLink === 'ethernet100'
      ? 'El puerto Fast Ethernet 100 Mbps cubre este bitrate con margen de picos.'
      : 'Wi-Fi 5 GHz (802.11ac) ofrece caudal suficiente para remuxes UHD y picos altos.';

  if (settings.targetBitrateMbps > linkCapMbps) {
    networkStatus = 'critical';
    networkMessage =
      settings.networkLink === 'ethernet100'
        ? 'Saturación en Ethernet 100 Mbps: este bitrate supera el límite físico del RJ45 (~92 Mbps reales). Cambia a Wi-Fi 5 GHz.'
        : 'Supera el caudal típico sostenido de Wi-Fi 5 GHz en Android TV. Reduce la distancia al router o baja la calidad.';
  } else if (settings.targetBitrateMbps > linkCapMbps * 0.78) {
    networkStatus = 'caution';
    networkMessage =
      settings.networkLink === 'ethernet100'
        ? 'Cerca del límite de Ethernet 100 Mbps: escenas complejas pueden provocar microcortes.'
        : 'Cerca del techo práctico del Wi-Fi 5 GHz. Prioriza NFSv3 y caché adelantada.';
  }

  const bytesPerSecMb = Math.max(0.5, settings.targetBitrateMbps / 8);
  const forwardWindowSec = Math.round(settings.demuxerMaxMb / bytesPerSecMb);
  const rewindWindowSec = Math.round(settings.demuxerBackMb / bytesPerSecMb);

  let overallLabel = 'Perfil estable para TCL C725';
  if (ramStatus === 'critical' || networkStatus === 'critical') {
    overallLabel = 'Ajuste requerido antes de reproducir';
  } else if (ramStatus === 'caution' || networkStatus === 'caution') {
    overallLabel = 'Cerca del límite recomendado';
  }

  return {
    totalCacheMb,
    ramBudgetRatio,
    ramStatus,
    ramMessage,
    linkCapMbps,
    networkStatus,
    networkMessage,
    rewindWindowSec,
    forwardWindowSec,
    overallLabel,
  };
}

export function formatTime(seconds: number): string {
  if (!Number.isFinite(seconds) || seconds < 0) return '00:00';
  const total = Math.floor(seconds);
  const hrs = Math.floor(total / 3600);
  const mins = Math.floor((total % 3600) / 60);
  const secs = total % 60;
  const pad = (n: number) => String(n).padStart(2, '0');
  if (hrs > 0) return `${hrs}:${pad(mins)}:${pad(secs)}`;
  return `${pad(mins)}:${pad(secs)}`;
}
