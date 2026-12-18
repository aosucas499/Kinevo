export type NavSection = 'home' | 'player' | 'network' | 'apk';

export type NetworkProtocol = 'SMB' | 'NFS' | 'USB' | 'LOCAL';

export type NetworkLinkType = 'ethernet100' | 'wifi5';

export type HwDecMode = 'mediacodec-copy' | 'mediacodec' | 'auto-safe' | 'no';

export type SubtitleFormat = 'ASS' | 'SSA' | 'SRT' | 'VTT' | 'PGS';

export type AudioOutputMode = 'earc-passthrough' | 'arc-dolby' | 'pcm-stereo';

export type BufferPresetId = 'balanced1080' | 'remux4kWifi' | 'ethernetSafe' | 'usbDirect';

export interface MediaSource {
  id: string;
  name: string;
  protocol: NetworkProtocol;
  protocolVersion: string;
  host: string;
  sharePath: string;
  port: number;
  username: string;
  notes: string;
  lastChecked: string;
}

export interface AudioTrackOption {
  id: string;
  label: string;
  language: string;
  codec: string;
  channels: string;
  bitrateKbps: number;
  nativeIndex?: number;
}

export interface AssStyle {
  name: string;
  fontName: string;
  fontSize: number;
  primaryColor: string;
  outlineColor: string;
  bold: boolean;
  italic: boolean;
  alignment: number;
  marginV: number;
}

export interface SubtitleCue {
  id: string;
  start: number;
  end: number;
  text: string;
  format: SubtitleFormat;
  styleName?: string;
  alignment?: number;
  color?: string;
  italic?: boolean;
  bold?: boolean;
  fontSize?: number;
  position?: { xPct: number; yPct: number };
}

export interface SubtitleTrack {
  id: string;
  label: string;
  language: string;
  format: SubtitleFormat;
  fileName?: string;
  cues: SubtitleCue[];
  styles?: Record<string, AssStyle>;
  playResX?: number;
  playResY?: number;
}

export interface DemoItem {
  id: string;
  title: string;
  subtitle: string;
  image: string;
  durationSec: number;
  videoSpec: string;
  audioSpec: string;
  bitrateMbps: number;
  recommendedSource: string;
  audioTracks: AudioTrackOption[];
  defaultSubtitleFormat: SubtitleFormat;
  cues: SubtitleCue[];
}

export interface PlayerSettings {
  networkLink: NetworkLinkType;
  targetBitrateMbps: number;
  demuxerMaxMb: number;
  demuxerBackMb: number;
  readaheadSeconds: number;
  autoReconnect: boolean;
  preferredProtocol: 'NFS' | 'SMB';
  hwDecMode: HwDecMode;
  matchFrameRate: boolean;
  hdrMode: 'auto' | 'dv-fallback' | 'hdr10';
  audioOutput: AudioOutputMode;
  passthroughAC3: boolean;
  passthroughEAC3: boolean;
  passthroughDTSHD: boolean;
  passthroughTrueHD: boolean;
  audioDelayMs: number;
  subtitleScale: number;
  subtitleMarginPct: number;
  subtitleDelayMs: number;
  preferredSubLang: string;
  preferredAudioLang: string;
  autoLoadExternalSubs: boolean;
  overrideAssFonts: boolean;
}

export interface TclHealthEvaluation {
  totalCacheMb: number;
  ramBudgetRatio: number;
  ramStatus: 'optimal' | 'caution' | 'critical';
  ramMessage: string;
  linkCapMbps: number;
  networkStatus: 'optimal' | 'caution' | 'critical';
  networkMessage: string;
  rewindWindowSec: number;
  forwardWindowSec: number;
  overallLabel: string;
}

export interface ActiveMedia {
  kind: 'demo' | 'local';
  title: string;
  subtitle?: string;
  src?: string;
  poster?: string;
  durationSec: number;
  videoSpec: string;
  bitrateMbps: number;
  audioTracks: AudioTrackOption[];
  fileSizeMb?: number;
  fileName?: string;
}
