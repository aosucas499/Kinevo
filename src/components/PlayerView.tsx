import { DragEvent, useEffect, useMemo, useRef, useState } from 'react';
import {
  AlertTriangle,
  AudioLines,
  Captions,
  ChevronLeft,
  Cpu,
  FastForward,
  FileUp,
  Maximize2,
  Minimize2,
  Pause,
  Play,
  Rewind,
  RotateCcw,
  RotateCw,
  SlidersHorizontal,
  Volume2,
  VolumeX,
  X,
} from 'lucide-react';
import { DEMO_ITEMS, evaluateTclHealth, formatTime } from '../data/defaults';
import { detectAndParseSubtitle, formatSubtitleBadge } from '../lib/subtitleParser';
import {
  ActiveMedia,
  AudioOutputMode,
  DemoItem,
  HwDecMode,
  PlayerSettings,
  SubtitleTrack,
} from '../types/kinevo';
import { SubtitleOverlay } from './SubtitleOverlay';

interface PlayerViewProps {
  media: ActiveMedia;
  settings: PlayerSettings;
  subtitleTracks: SubtitleTrack[];
  activeSubtitleId: string;
  selectedAudioId: string;
  onUpdateSettings: (patch: Partial<PlayerSettings>) => void;
  onSelectSubtitleId: (id: string) => void;
  onAddSubtitleTrack: (track: SubtitleTrack) => void;
  onSelectAudioId: (id: string) => void;
  onLoadVideoFile: (file: File) => void;
  onSelectDemo: (demo: DemoItem) => void;
  onBackHome: () => void;
  onNotify: (msg: string) => void;
}

type DrawerTab = 'audio' | 'subs' | 'video';

export function PlayerView({
  media,
  settings,
  subtitleTracks,
  activeSubtitleId,
  selectedAudioId,
  onUpdateSettings,
  onSelectSubtitleId,
  onAddSubtitleTrack,
  onSelectAudioId,
  onLoadVideoFile,
  onSelectDemo,
  onBackHome,
  onNotify,
}: PlayerViewProps) {
  const containerRef = useRef<HTMLDivElement>(null);
  const videoRef = useRef<HTMLVideoElement>(null);
  const subInputRef = useRef<HTMLInputElement>(null);
  const hideTimerRef = useRef<number | null>(null);

  const [isPlaying, setIsPlaying] = useState(true);
  const [currentTime, setCurrentTime] = useState(0);
  const [duration, setDuration] = useState(media.durationSec || 180);
  const [volume, setVolume] = useState(0.85);
  const [isMuted, setIsMuted] = useState(false);
  const [playbackRate, setPlaybackRate] = useState(1);
  const [osdVisible, setOsdVisible] = useState(true);
  const [drawerOpen, setDrawerOpen] = useState(false);
  const [drawerTab, setDrawerTab] = useState<DrawerTab>('subs');
  const [isFullscreen, setIsFullscreen] = useState(false);
  const [isDragging, setIsDragging] = useState(false);
  const [codecError, setCodecError] = useState<string | null>(null);
  const [nativeAudioTracks, setNativeAudioTracks] = useState<Array<{ id: string; label: string; language: string; index: number }>>([]);
  const [seekBadge, setSeekBadge] = useState<string | null>(null);
  const seekBadgeTimer = useRef<number | null>(null);

  const health = useMemo(() => evaluateTclHealth(settings), [settings]);

  const activeSubTrack = useMemo(
    () => subtitleTracks.find((t) => t.id === activeSubtitleId) ?? null,
    [subtitleTracks, activeSubtitleId],
  );

  // Reiniciar estado al cambiar de archivo o escena demo
  useEffect(() => {
    setCurrentTime(0);
    setDuration(media.durationSec || 180);
    setCodecError(null);
    setNativeAudioTracks([]);
    setIsPlaying(true);
    setOsdVisible(true);
  }, [media.src, media.title, media.durationSec]);

  // Motor de reloj para escenas de prueba (demo)
  useEffect(() => {
    if (media.kind !== 'demo' || !isPlaying) return;
    const interval = window.setInterval(() => {
      setCurrentTime((prev) => {
        const next = prev + 0.1 * playbackRate;
        if (next >= duration) return 0;
        return next;
      });
    }, 100);
    return () => window.clearInterval(interval);
  }, [media.kind, isPlaying, playbackRate, duration]);

  // Sincronizar velocidad y volumen con <video>
  useEffect(() => {
    const el = videoRef.current;
    if (!el || media.kind !== 'local') return;
    el.volume = isMuted ? 0 : volume;
    el.playbackRate = playbackRate;
  }, [volume, isMuted, playbackRate, media.kind]);

  // Auto-ocultado del OSD durante reproducción
  const pokeOsd = () => {
    setOsdVisible(true);
    if (hideTimerRef.current) window.clearTimeout(hideTimerRef.current);
    if (isPlaying && !drawerOpen) {
      hideTimerRef.current = window.setTimeout(() => setOsdVisible(false), 4200);
    }
  };

  useEffect(() => {
    if (!isPlaying || drawerOpen) {
      setOsdVisible(true);
      if (hideTimerRef.current) window.clearTimeout(hideTimerRef.current);
    } else {
      pokeOsd();
    }
    return () => {
      if (hideTimerRef.current) window.clearTimeout(hideTimerRef.current);
    };
  }, [isPlaying, drawerOpen]);

  // Detectar salida de pantalla completa
  useEffect(() => {
    const onFsChange = () => setIsFullscreen(Boolean(document.fullscreenElement));
    document.addEventListener('fullscreenchange', onFsChange);
    return () => document.removeEventListener('fullscreenchange', onFsChange);
  }, []);

  const flashSeek = (label: string) => {
    setSeekBadge(label);
    if (seekBadgeTimer.current) window.clearTimeout(seekBadgeTimer.current);
    seekBadgeTimer.current = window.setTimeout(() => setSeekBadge(null), 900);
  };

  const togglePlay = () => {
    if (media.kind === 'local' && videoRef.current) {
      if (videoRef.current.paused) {
        videoRef.current.play().catch(() => {
          setCodecError('El navegador no pudo iniciar este archivo. Si es MKV/HEVC/AVI, el APK nativo con libmpv lo reproduce sin restricciones.');
        });
      } else {
        videoRef.current.pause();
      }
    } else {
      setIsPlaying((prev) => !prev);
    }
    pokeOsd();
  };

  const seekTo = (targetSec: number) => {
    const clamped = Math.max(0, Math.min(duration || 1, targetSec));
    if (media.kind === 'local' && videoRef.current) {
      videoRef.current.currentTime = clamped;
    }
    setCurrentTime(clamped);
    pokeOsd();
  };

  const seekBy = (delta: number) => {
    seekTo(currentTime + delta);
    flashSeek(delta > 0 ? `+${delta} s` : `${delta} s`);
  };

  const toggleFullscreen = () => {
    if (!containerRef.current) return;
    if (document.fullscreenElement) {
      document.exitFullscreen().catch(() => {});
    } else {
      containerRef.current.requestFullscreen?.().catch(() => {});
    }
  };

  // Atajos de teclado / mando Android TV D-Pad
  useEffect(() => {
    const onKeyDown = (e: KeyboardEvent) => {
      const target = e.target as HTMLElement | null;
      if (target && ['INPUT', 'TEXTAREA', 'SELECT'].includes(target.tagName)) return;

      if (e.code === 'Space') {
        e.preventDefault();
        togglePlay();
      } else if (e.key === 'ArrowLeft' || e.key.toLowerCase() === 'j') {
        e.preventDefault();
        seekBy(e.shiftKey ? -30 : -10);
      } else if (e.key === 'ArrowRight' || e.key.toLowerCase() === 'l') {
        e.preventDefault();
        seekBy(e.shiftKey ? 30 : 10);
      } else if (e.key.toLowerCase() === 'm') {
        e.preventDefault();
        setIsMuted((prev) => !prev);
        pokeOsd();
      } else if (e.key.toLowerCase() === 'f') {
        e.preventDefault();
        toggleFullscreen();
      } else if (e.key === 'Escape' && drawerOpen) {
        setDrawerOpen(false);
      }
    };
    window.addEventListener('keydown', onKeyDown);
    return () => window.removeEventListener('keydown', onKeyDown);
  });

  const handleSubtitleUpload = async (file: File) => {
    const content = await file.text();
    const track = detectAndParseSubtitle(content, file.name);
    onAddSubtitleTrack(track);
    onNotify(`Subtítulo cargado: ${track.format} (${track.cues.length} líneas)`);
  };

  const handleDrop = (e: DragEvent<HTMLDivElement>) => {
    e.preventDefault();
    setIsDragging(false);
    const files = Array.from(e.dataTransfer.files);
    if (files.length === 0) return;

    const videoFile = files.find((f) => /\.(mp4|mkv|webm|mov|avi|m4v|ts|m2ts)$/i.test(f.name) || f.type.startsWith('video/'));
    const subFile = files.find((f) => /\.(ass|ssa|srt|vtt)$/i.test(f.name));

    if (videoFile) onLoadVideoFile(videoFile);
    if (subFile) handleSubtitleUpload(subFile);
  };

  const handleSelectNativeAudio = (index: number, id: string) => {
    onSelectAudioId(id);
    const el = videoRef.current as (HTMLVideoElement & {
      audioTracks?: { length: number; [k: number]: { enabled: boolean } };
    }) | null;
    if (el?.audioTracks) {
      for (let i = 0; i < el.audioTracks.length; i++) {
        el.audioTracks[i].enabled = i === index;
      }
    }
    onNotify('Pista de audio actualizada');
  };

  const progressPct = duration > 0 ? Math.min(100, (currentTime / duration) * 100) : 0;
  const backWindowPct = duration > 0 ? Math.min(progressPct, (health.rewindWindowSec / duration) * 100) : 0;
  const fwdWindowPct = duration > 0 ? Math.min(100 - progressPct, (health.forwardWindowSec / duration) * 100) : 0;

  return (
    <div className="mx-auto max-w-[1440px] px-4 pb-16 pt-4 sm:px-6">
      <input
        ref={subInputRef}
        type="file"
        accept=".ass,.ssa,.srt,.vtt"
        className="hidden"
        onChange={(e) => {
          const file = e.target.files?.[0];
          if (file) handleSubtitleUpload(file);
          e.target.value = '';
        }}
      />

      {/* Escenario principal 16:9 OLED */}
      <div
        ref={containerRef}
        onMouseMove={pokeOsd}
        onDragOver={(e) => {
          e.preventDefault();
          setIsDragging(true);
        }}
        onDragLeave={() => setIsDragging(false)}
        onDrop={handleDrop}
        className={`relative aspect-video w-full overflow-hidden rounded-xl border bg-black transition-colors ${
          isDragging ? 'border-[#F59E0B]' : 'border-white/[0.1]'
        }`}
      >
        {/* Capa de vídeo real o demo cinematográfica */}
        {media.kind === 'local' && media.src ? (
          <video
            ref={videoRef}
            src={media.src}
            autoPlay
            playsInline
            onClick={togglePlay}
            onPlay={() => setIsPlaying(true)}
            onPause={() => setIsPlaying(false)}
            onTimeUpdate={(e) => setCurrentTime(e.currentTarget.currentTime)}
            onLoadedMetadata={(e) => {
              const el = e.currentTarget as HTMLVideoElement & {
                audioTracks?: { length: number; [k: number]: { id?: string; label?: string; language?: string; enabled: boolean } };
              };
              if (Number.isFinite(el.duration) && el.duration > 0) setDuration(el.duration);
              if (el.audioTracks && el.audioTracks.length > 0) {
                const list: Array<{ id: string; label: string; language: string; index: number }> = [];
                for (let i = 0; i < el.audioTracks.length; i++) {
                  const t = el.audioTracks[i];
                  list.push({
                    id: t.id || `native-${i}`,
                    label: t.label || `Pista ${i + 1} (${t.language || 'und'})`,
                    language: t.language || 'und',
                    index: i,
                  });
                }
                setNativeAudioTracks(list);
              }
            }}
            onError={() =>
              setCodecError(
                'Tu navegador no incluye decodificador nativo para este contenedor o códec (p. ej. HEVC 10-bit, DTS o MKV). En tu TCL C725, el proyecto APK con libmpv lo reproduce por hardware.',
              )
            }
            className="h-full w-full cursor-pointer object-contain bg-black"
          />
        ) : (
          <div onClick={togglePlay} className="relative h-full w-full cursor-pointer overflow-hidden bg-black">
            <img
              src={media.poster}
              alt={media.title}
              referrerPolicy="no-referrer"
              style={{
                transform: isPlaying ? 'scale(1.045)' : 'scale(1.0)',
                transition: 'transform 14s ease-out',
              }}
              className="h-full w-full object-cover opacity-90"
            />
            <div aria-hidden="true" className="absolute inset-0 bg-gradient-to-t from-black/75 via-transparent to-black/45" />
          </div>
        )}

        {/* Capa real de subtítulos ASS / SSA / PGS / SRT / VTT */}
        {activeSubTrack && activeSubTrack.cues.length > 0 && (
          <SubtitleOverlay
            cues={activeSubTrack.cues}
            currentTimeSec={currentTime}
            delayMs={settings.subtitleDelayMs}
            scalePct={settings.subtitleScale}
            marginPct={settings.subtitleMarginPct}
            overrideAssStyles={settings.overrideAssFonts}
            osdVisible={osdVisible}
          />
        )}

        {/* Feedback momentáneo de salto ±10 / ±30s */}
        {seekBadge && (
          <div className="pointer-events-none absolute inset-0 z-30 flex items-center justify-center">
            <div className="rounded-lg border border-[#F59E0B]/40 bg-black/75 px-5 py-2.5 font-mono text-lg font-medium text-[#FBBF24] tabular-nums backdrop-blur-sm">
              {seekBadge}
            </div>
          </div>
        )}

        {/* Aviso al arrastrar archivo */}
        {isDragging && (
          <div className="pointer-events-none absolute inset-0 z-40 flex flex-col items-center justify-center bg-black/80 backdrop-blur-sm">
            <FileUp className="h-10 w-10 text-[#F59E0B]" aria-hidden="true" />
            <p className="mt-3 font-display text-xl font-semibold text-white">
              Suelta tu vídeo o subtítulo (.ass, .srt, .vtt)
            </p>
          </div>
        )}

        {/* Aviso honesto de códec no soportado por el navegador */}
        {codecError && (
          <div className="absolute inset-x-6 top-20 z-30 mx-auto max-w-2xl rounded-lg border border-amber-500/40 bg-[#12100B]/95 p-4 text-sm text-amber-100 backdrop-blur-md">
            <div className="flex items-start gap-3">
              <AlertTriangle className="mt-0.5 h-5 w-5 shrink-0 text-[#F59E0B]" aria-hidden="true" />
              <div className="flex-1">
                <p className="font-medium text-white">Limitación de códec del navegador</p>
                <p className="mt-1 leading-relaxed text-zinc-300">{codecError}</p>
              </div>
              <button
                type="button"
                onClick={() => setCodecError(null)}
                className="tv-focusable rounded p-1 text-zinc-400 hover:text-white"
                aria-label="Cerrar aviso"
              >
                <X className="h-4 w-4" />
              </button>
            </div>
          </div>
        )}

        {/* OSD superior minimalista */}
        <div
          className={`absolute inset-x-0 top-0 z-20 flex items-center justify-between gap-4 bg-gradient-to-b from-black/85 via-black/45 to-transparent px-5 pb-10 pt-4 transition-opacity duration-200 ${
            osdVisible ? 'opacity-100' : 'pointer-events-none opacity-0'
          }`}
        >
          <div className="flex min-w-0 items-center gap-3">
            <button
              type="button"
              onClick={onBackHome}
              className="tv-focusable rounded-md p-2 text-zinc-300 transition-colors hover:bg-white/10 hover:text-white"
              aria-label="Volver al inicio"
            >
              <ChevronLeft className="h-5 w-5" />
            </button>
            <div className="min-w-0">
              <h2 className="truncate font-display text-lg font-semibold text-white sm:text-xl">
                {media.title}
              </h2>
              <p className="truncate text-xs text-zinc-300">
                {media.videoSpec}
                <span aria-hidden="true" className="mx-2 text-white/30">
                  ·
                </span>
                <span className="font-mono text-[#FBBF24]">{settings.hwDecMode}</span>
                {activeSubTrack && (
                  <>
                    <span aria-hidden="true" className="mx-2 text-white/30">
                      ·
                    </span>
                    <span>{formatSubtitleBadge(activeSubTrack.format)}</span>
                  </>
                )}
              </p>
            </div>
          </div>

          <div className="flex shrink-0 items-center gap-2">
            <button
              type="button"
              onClick={() => subInputRef.current?.click()}
              className="tv-focusable hidden items-center gap-1.5 rounded-md border border-white/15 bg-black/50 px-3 py-1.5 text-xs font-medium text-zinc-100 backdrop-blur-sm transition-colors hover:border-[#F59E0B]/60 sm:inline-flex"
            >
              <Captions className="h-3.5 w-3.5 text-[#F59E0B]" aria-hidden="true" />
              Cargar subtítulo
            </button>
            <button
              type="button"
              onClick={() => setDrawerOpen((prev) => !prev)}
              className="tv-focusable inline-flex items-center gap-1.5 rounded-md border border-white/15 bg-black/50 px-3 py-1.5 text-xs font-medium text-zinc-100 backdrop-blur-sm transition-colors hover:border-[#F59E0B]/60"
            >
              <SlidersHorizontal className="h-3.5 w-3.5 text-[#F59E0B]" aria-hidden="true" />
              Ajustes
            </button>
          </div>
        </div>

        {/* OSD inferior con visualización de caché de rebobinado y avance */}
        <div
          className={`absolute inset-x-0 bottom-0 z-20 bg-gradient-to-t from-black/95 via-black/70 to-transparent px-5 pb-4 pt-12 transition-opacity duration-200 ${
            osdVisible ? 'opacity-100' : 'pointer-events-none opacity-0'
          }`}
        >
          {/* Barra de progreso con ventanas reales de buffer atrás/adelante */}
          <div className="relative mb-3 flex items-center">
            <div className="relative h-1.5 w-full overflow-hidden rounded-full bg-white/15">
              {/* Ventana de rebobinado retenida en RAM */}
              <div
                aria-hidden="true"
                style={{
                  left: `${Math.max(0, progressPct - backWindowPct)}%`,
                  width: `${backWindowPct}%`,
                }}
                className="absolute inset-y-0 bg-amber-500/35"
              />
              {/* Ventana adelantada en caché */}
              <div
                aria-hidden="true"
                style={{
                  left: `${progressPct}%`,
                  width: `${fwdWindowPct}%`,
                }}
                className="absolute inset-y-0 bg-white/30"
              />
              {/* Progreso reproducido */}
              <div
                aria-hidden="true"
                style={{ width: `${progressPct}%` }}
                className="absolute inset-y-0 left-0 bg-[#F59E0B]"
              />
            </div>
            <input
              type="range"
              aria-label="Posición de reproducción"
              min={0}
              max={duration || 1}
              step={0.1}
              value={Math.min(duration, currentTime)}
              onChange={(e) => seekTo(Number(e.target.value))}
              className="absolute inset-0 h-5 w-full cursor-pointer opacity-0"
            />
          </div>

          <div className="flex flex-wrap items-center justify-between gap-3">
            <div className="flex items-center gap-1 sm:gap-2">
              <button
                type="button"
                onClick={() => seekBy(-30)}
                className="tv-focusable inline-flex items-center gap-1 rounded-md px-2 py-1.5 text-xs font-medium text-zinc-300 transition-colors hover:bg-white/10 hover:text-white"
                title="Retroceder 30 segundos"
              >
                <Rewind className="h-4 w-4" aria-hidden="true" />
                <span className="hidden font-mono tabular-nums sm:inline">30</span>
              </button>
              <button
                type="button"
                onClick={() => seekBy(-10)}
                className="tv-focusable inline-flex items-center gap-1 rounded-md px-2 py-1.5 text-xs font-medium text-zinc-300 transition-colors hover:bg-white/10 hover:text-white"
                title="Retroceder 10 segundos (←)"
              >
                <RotateCcw className="h-4 w-4" aria-hidden="true" />
                <span className="hidden font-mono tabular-nums sm:inline">10</span>
              </button>
              <button
                type="button"
                onClick={togglePlay}
                className="tv-focusable mx-1 flex h-10 w-10 items-center justify-center rounded-full bg-[#F59E0B] text-[#09090B] transition-colors hover:bg-[#FBBF24]"
                aria-label={isPlaying ? 'Pausar' : 'Reproducir'}
              >
                {isPlaying ? <Pause className="h-5 w-5 fill-current" /> : <Play className="ml-0.5 h-5 w-5 fill-current" />}
              </button>
              <button
                type="button"
                onClick={() => seekBy(10)}
                className="tv-focusable inline-flex items-center gap-1 rounded-md px-2 py-1.5 text-xs font-medium text-zinc-300 transition-colors hover:bg-white/10 hover:text-white"
                title="Avanzar 10 segundos (→)"
              >
                <RotateCw className="h-4 w-4" aria-hidden="true" />
                <span className="hidden font-mono tabular-nums sm:inline">10</span>
              </button>
              <button
                type="button"
                onClick={() => seekBy(30)}
                className="tv-focusable inline-flex items-center gap-1 rounded-md px-2 py-1.5 text-xs font-medium text-zinc-300 transition-colors hover:bg-white/10 hover:text-white"
                title="Avanzar 30 segundos"
              >
                <FastForward className="h-4 w-4" aria-hidden="true" />
                <span className="hidden font-mono tabular-nums sm:inline">30</span>
              </button>

              <span className="ml-2 font-mono text-xs text-zinc-200 tabular-nums sm:text-sm">
                {formatTime(currentTime)} <span className="text-zinc-500">/</span> {formatTime(duration)}
              </span>
            </div>

            <div className="flex items-center gap-2 sm:gap-3">
              <div className="hidden items-center gap-2 md:flex">
                <button
                  type="button"
                  onClick={() => setIsMuted((prev) => !prev)}
                  className="tv-focusable rounded p-1.5 text-zinc-300 hover:bg-white/10 hover:text-white"
                  aria-label={isMuted ? 'Activar sonido' : 'Silenciar'}
                >
                  {isMuted || volume === 0 ? <VolumeX className="h-4 w-4" /> : <Volume2 className="h-4 w-4" />}
                </button>
                <input
                  type="range"
                  aria-label="Volumen"
                  min={0}
                  max={1}
                  step={0.05}
                  value={isMuted ? 0 : volume}
                  onChange={(e) => {
                    setIsMuted(false);
                    setVolume(Number(e.target.value));
                  }}
                  className="kinevo-slider w-20"
                />
              </div>

              <button
                type="button"
                onClick={() => {
                  const rates = [0.75, 1, 1.25, 1.5, 2];
                  const next = rates[(rates.indexOf(playbackRate) + 1) % rates.length];
                  setPlaybackRate(next);
                }}
                className="tv-focusable rounded-md px-2 py-1 font-mono text-xs text-zinc-300 tabular-nums transition-colors hover:bg-white/10 hover:text-white"
                title="Velocidad de reproducción"
              >
                {playbackRate}×
              </button>

              <button
                type="button"
                onClick={() => {
                  setDrawerTab('audio');
                  setDrawerOpen(true);
                }}
                className="tv-focusable rounded-md p-1.5 text-zinc-300 transition-colors hover:bg-white/10 hover:text-white"
                aria-label="Pistas de audio"
                title="Audio"
              >
                <AudioLines className="h-4 w-4" />
              </button>
              <button
                type="button"
                onClick={() => {
                  setDrawerTab('subs');
                  setDrawerOpen(true);
                }}
                className="tv-focusable rounded-md p-1.5 text-zinc-300 transition-colors hover:bg-white/10 hover:text-white"
                aria-label="Subtítulos"
                title="Subtítulos"
              >
                <Captions className="h-4 w-4" />
              </button>
              <button
                type="button"
                onClick={toggleFullscreen}
                className="tv-focusable rounded-md p-1.5 text-zinc-300 transition-colors hover:bg-white/10 hover:text-white"
                aria-label={isFullscreen ? 'Salir de pantalla completa' : 'Pantalla completa'}
              >
                {isFullscreen ? <Minimize2 className="h-4 w-4" /> : <Maximize2 className="h-4 w-4" />}
              </button>
            </div>
          </div>
        </div>

        {/* Panel lateral de Audio, Subtítulos y Aceleración HW */}
        {drawerOpen && (
          <aside
            aria-label="Ajustes de reproducción"
            className="absolute inset-y-0 right-0 z-30 flex w-full max-w-[360px] flex-col border-l border-white/[0.1] bg-[#0B0C10]/96 backdrop-blur-xl"
          >
            <div className="flex items-center justify-between border-b border-white/[0.08] px-5 py-4">
              <div className="flex items-center gap-1">
                {(
                  [
                    { id: 'subs', label: 'Subtítulos', icon: Captions },
                    { id: 'audio', label: 'Audio', icon: AudioLines },
                    { id: 'video', label: 'Vídeo / HW', icon: Cpu },
                  ] as const
                ).map((tab) => {
                  const Icon = tab.icon;
                  const active = drawerTab === tab.id;
                  return (
                    <button
                      key={tab.id}
                      type="button"
                      onClick={() => setDrawerTab(tab.id)}
                      className={`tv-focusable inline-flex items-center gap-1.5 whitespace-nowrap rounded-md px-2.5 py-1.5 text-xs font-medium transition-colors ${
                        active ? 'bg-[#F59E0B]/15 text-[#FBBF24]' : 'text-zinc-400 hover:text-zinc-100'
                      }`}
                    >
                      <Icon className="h-3.5 w-3.5" aria-hidden="true" />
                      {tab.label}
                    </button>
                  );
                })}
              </div>
              <button
                type="button"
                onClick={() => setDrawerOpen(false)}
                className="tv-focusable rounded p-1 text-zinc-400 hover:text-white"
                aria-label="Cerrar ajustes"
              >
                <X className="h-4 w-4" />
              </button>
            </div>

            <div className="flex-1 overflow-y-auto px-5 py-5 text-sm">
              {drawerTab === 'subs' && (
                <div className="space-y-6">
                  <div>
                    <div className="mb-2 flex items-center justify-between">
                      <span className="text-xs font-medium text-zinc-400">Pista activa</span>
                      <button
                        type="button"
                        onClick={() => subInputRef.current?.click()}
                        className="tv-focusable text-xs font-medium text-[#F59E0B] hover:text-[#FBBF24]"
                      >
                        + Cargar .ass / .srt / .vtt
                      </button>
                    </div>
                    <div className="space-y-1">
                      <button
                        type="button"
                        onClick={() => onSelectSubtitleId('off')}
                        className={`tv-focusable flex w-full items-center justify-between rounded-md px-3 py-2 text-left text-xs transition-colors ${
                          activeSubtitleId === 'off'
                            ? 'bg-white/10 font-medium text-white'
                            : 'text-zinc-400 hover:bg-white/[0.04] hover:text-zinc-200'
                        }`}
                      >
                        <span>Desactivados</span>
                      </button>
                      {subtitleTracks.map((track) => (
                        <button
                          key={track.id}
                          type="button"
                          onClick={() => onSelectSubtitleId(track.id)}
                          className={`tv-focusable flex w-full items-center justify-between gap-2 rounded-md px-3 py-2 text-left text-xs transition-colors ${
                            activeSubtitleId === track.id
                              ? 'bg-[#F59E0B]/15 font-medium text-[#FBBF24]'
                              : 'text-zinc-300 hover:bg-white/[0.04]'
                          }`}
                        >
                          <span className="truncate">{track.label}</span>
                          <span className="shrink-0 font-mono text-[11px] text-zinc-400">
                            {track.format}
                          </span>
                        </button>
                      ))}
                    </div>
                  </div>

                  <div>
                    <div className="mb-2 flex justify-between text-xs">
                      <span className="text-zinc-400">Tamaño de fuente</span>
                      <span className="font-mono text-white tabular-nums">{settings.subtitleScale}%</span>
                    </div>
                    <input
                      type="range"
                      min={70}
                      max={150}
                      step={5}
                      value={settings.subtitleScale}
                      onChange={(e) => onUpdateSettings({ subtitleScale: Number(e.target.value) })}
                      className="kinevo-slider w-full"
                    />
                  </div>

                  <div>
                    <div className="mb-2 flex justify-between text-xs">
                      <span className="text-zinc-400">Margen inferior</span>
                      <span className="font-mono text-white tabular-nums">{settings.subtitleMarginPct}%</span>
                    </div>
                    <input
                      type="range"
                      min={3}
                      max={20}
                      step={1}
                      value={settings.subtitleMarginPct}
                      onChange={(e) => onUpdateSettings({ subtitleMarginPct: Number(e.target.value) })}
                      className="kinevo-slider w-full"
                    />
                  </div>

                  <div>
                    <div className="mb-2 flex items-center justify-between text-xs">
                      <span className="text-zinc-400">Sincronía (retardo)</span>
                      <span className="font-mono text-white tabular-nums">
                        {settings.subtitleDelayMs > 0 ? `+${settings.subtitleDelayMs}` : settings.subtitleDelayMs} ms
                      </span>
                    </div>
                    <div className="flex items-center gap-2">
                      <button
                        type="button"
                        onClick={() => onUpdateSettings({ subtitleDelayMs: settings.subtitleDelayMs - 100 })}
                        className="tv-focusable flex-1 rounded-md border border-white/10 py-1.5 font-mono text-xs text-zinc-200 hover:border-white/30"
                      >
                        -100 ms
                      </button>
                      <button
                        type="button"
                        onClick={() => onUpdateSettings({ subtitleDelayMs: 0 })}
                        className="tv-focusable rounded-md border border-white/10 px-3 py-1.5 text-xs text-zinc-400 hover:text-white"
                      >
                        0
                      </button>
                      <button
                        type="button"
                        onClick={() => onUpdateSettings({ subtitleDelayMs: settings.subtitleDelayMs + 100 })}
                        className="tv-focusable flex-1 rounded-md border border-white/10 py-1.5 font-mono text-xs text-zinc-200 hover:border-white/30"
                      >
                        +100 ms
                      </button>
                    </div>
                  </div>

                  <label className="flex cursor-pointer items-center justify-between gap-3 border-t border-white/[0.08] pt-4 text-xs text-zinc-300">
                    <span>Ignorar estilos y fuentes ASS originales</span>
                    <input
                      type="checkbox"
                      checked={settings.overrideAssFonts}
                      onChange={(e) => onUpdateSettings({ overrideAssFonts: e.target.checked })}
                      className="h-4 w-4 accent-[#F59E0B]"
                    />
                  </label>
                </div>
              )}

              {drawerTab === 'audio' && (
                <div className="space-y-6">
                  <div>
                    <p className="mb-2 text-xs font-medium text-zinc-400">
                      Pistas disponibles {nativeAudioTracks.length > 0 ? '(detectadas del archivo)' : '(perfil)'}
                    </p>
                    <div className="space-y-1">
                      {nativeAudioTracks.length > 0
                        ? nativeAudioTracks.map((t) => (
                            <button
                              key={t.id}
                              type="button"
                              onClick={() => handleSelectNativeAudio(t.index, t.id)}
                              className={`tv-focusable flex w-full items-center justify-between rounded-md px-3 py-2 text-left text-xs ${
                                selectedAudioId === t.id
                                  ? 'bg-[#F59E0B]/15 font-medium text-[#FBBF24]'
                                  : 'text-zinc-300 hover:bg-white/[0.04]'
                              }`}
                            >
                              <span className="truncate">{t.label}</span>
                              <span className="font-mono text-[11px] text-zinc-400">{t.language}</span>
                            </button>
                          ))
                        : media.audioTracks.map((t) => (
                            <button
                              key={t.id}
                              type="button"
                              onClick={() => {
                                onSelectAudioId(t.id);
                                onNotify(`Audio seleccionado: ${t.label}`);
                              }}
                              className={`tv-focusable flex w-full items-center justify-between rounded-md px-3 py-2 text-left text-xs ${
                                selectedAudioId === t.id
                                  ? 'bg-[#F59E0B]/15 font-medium text-[#FBBF24]'
                                  : 'text-zinc-300 hover:bg-white/[0.04]'
                              }`}
                            >
                              <span className="truncate">{t.label}</span>
                              <span className="font-mono text-[11px] text-zinc-400 tabular-nums">
                                {t.bitrateKbps} kbps
                              </span>
                            </button>
                          ))}
                    </div>
                  </div>

                  <div>
                    <p className="mb-2 text-xs font-medium text-zinc-400">Salida de audio (TCL C725)</p>
                    <div className="grid grid-cols-1 gap-1.5">
                      {(
                        [
                          { id: 'earc-passthrough', label: 'HDMI eARC Passthrough', desc: 'Dolby Atmos / DTS-HD directo' },
                          { id: 'arc-dolby', label: 'HDMI ARC (Dolby Digital)', desc: 'Compatible con barras 5.1' },
                          { id: 'pcm-stereo', label: 'PCM estéreo', desc: 'Altavoces integrados Onkyo' },
                        ] as Array<{ id: AudioOutputMode; label: string; desc: string }>
                      ).map((opt) => (
                        <button
                          key={opt.id}
                          type="button"
                          onClick={() => onUpdateSettings({ audioOutput: opt.id })}
                          className={`tv-focusable rounded-md border px-3 py-2 text-left transition-colors ${
                            settings.audioOutput === opt.id
                              ? 'border-[#F59E0B]/60 bg-[#F59E0B]/10 text-white'
                              : 'border-white/[0.08] text-zinc-300 hover:border-white/20'
                          }`}
                        >
                          <p className="text-xs font-medium">{opt.label}</p>
                          <p className="text-[11px] text-zinc-400">{opt.desc}</p>
                        </button>
                      ))}
                    </div>
                  </div>

                  <div>
                    <div className="mb-2 flex items-center justify-between text-xs">
                      <span className="text-zinc-400">Sincronía de audio</span>
                      <span className="font-mono text-white tabular-nums">
                        {settings.audioDelayMs > 0 ? `+${settings.audioDelayMs}` : settings.audioDelayMs} ms
                      </span>
                    </div>
                    <div className="flex items-center gap-2">
                      <button
                        type="button"
                        onClick={() => onUpdateSettings({ audioDelayMs: settings.audioDelayMs - 50 })}
                        className="tv-focusable flex-1 rounded-md border border-white/10 py-1.5 font-mono text-xs text-zinc-200 hover:border-white/30"
                      >
                        -50 ms
                      </button>
                      <button
                        type="button"
                        onClick={() => onUpdateSettings({ audioDelayMs: 0 })}
                        className="tv-focusable rounded-md border border-white/10 px-3 py-1.5 text-xs text-zinc-400 hover:text-white"
                      >
                        0
                      </button>
                      <button
                        type="button"
                        onClick={() => onUpdateSettings({ audioDelayMs: settings.audioDelayMs + 50 })}
                        className="tv-focusable flex-1 rounded-md border border-white/10 py-1.5 font-mono text-xs text-zinc-200 hover:border-white/30"
                      >
                        +50 ms
                      </button>
                    </div>
                  </div>
                </div>
              )}

              {drawerTab === 'video' && (
                <div className="space-y-6">
                  <div>
                    <p className="mb-2 text-xs font-medium text-zinc-400">
                      Aceleración HW (Realtek RTD2851)
                    </p>
                    <div className="space-y-1.5">
                      {(
                        [
                          { id: 'mediacodec-copy', label: 'mediacodec-copy (Recomendado)', desc: 'Estable en TCL C725 con libass y 4K 10-bit.' },
                          { id: 'mediacodec', label: 'mediacodec (Zero-copy)', desc: 'Menor consumo CPU en archivos UHD sin filtros.' },
                          { id: 'auto-safe', label: 'auto-safe', desc: 'Alterna automáticamente según el códec.' },
                          { id: 'no', label: 'Software (CPU)', desc: 'Solo respaldo para archivos VC-1 o antiguos.' },
                        ] as Array<{ id: HwDecMode; label: string; desc: string }>
                      ).map((mode) => (
                        <button
                          key={mode.id}
                          type="button"
                          onClick={() => onUpdateSettings({ hwDecMode: mode.id })}
                          className={`tv-focusable w-full rounded-md border px-3 py-2 text-left transition-colors ${
                            settings.hwDecMode === mode.id
                              ? 'border-[#F59E0B]/60 bg-[#F59E0B]/10 text-white'
                              : 'border-white/[0.08] text-zinc-300 hover:border-white/20'
                          }`}
                        >
                          <p className="font-mono text-xs font-medium">{mode.label}</p>
                          <p className="mt-0.5 text-[11px] text-zinc-400">{mode.desc}</p>
                        </button>
                      ))}
                    </div>
                  </div>

                  <div className="space-y-3 border-t border-white/[0.08] pt-4 text-xs text-zinc-300">
                    <label className="flex cursor-pointer items-center justify-between gap-3">
                      <span>Igualar tasa de refresco (24p / 50p / 60p)</span>
                      <input
                        type="checkbox"
                        checked={settings.matchFrameRate}
                        onChange={(e) => onUpdateSettings({ matchFrameRate: e.target.checked })}
                        className="h-4 w-4 accent-[#F59E0B]"
                      />
                    </label>
                    <label className="flex cursor-pointer items-center justify-between gap-3">
                      <span>Cargar subtítulos externos automáticamente</span>
                      <input
                        type="checkbox"
                        checked={settings.autoLoadExternalSubs}
                        onChange={(e) => onUpdateSettings({ autoLoadExternalSubs: e.target.checked })}
                        className="h-4 w-4 accent-[#F59E0B]"
                      />
                    </label>
                  </div>

                  <div className="border-t border-white/[0.08] pt-4 text-xs">
                    <p className="text-zinc-400">Buffer en uso (se exporta al APK)</p>
                    <p className="mt-1 font-mono text-white tabular-nums">
                      -{health.rewindWindowSec}s / +{health.forwardWindowSec}s · {health.totalCacheMb} MB RAM
                    </p>
                  </div>
                </div>
              )}
            </div>
          </aside>
        )}
      </div>

      {/* Franja inferior de escena rápida y atajos del mando */}
      <div className="mt-5 flex flex-wrap items-center justify-between gap-4 border-b border-white/[0.08] pb-5">
        <div className="flex flex-wrap items-center gap-2 text-xs text-zinc-400">
          <span className="text-zinc-500">Atajos D-Pad:</span>
          <span className="font-mono text-zinc-300">Espacio</span> pausa
          <span aria-hidden="true">·</span>
          <span className="font-mono text-zinc-300">← / →</span> ±10 s
          <span aria-hidden="true">·</span>
          <span className="font-mono text-zinc-300">Shift + ←/→</span> ±30 s
          <span aria-hidden="true">·</span>
          <span className="font-mono text-zinc-300">M</span> silencio
          <span aria-hidden="true">·</span>
          <span className="font-mono text-zinc-300">F</span> pantalla completa
        </div>

        <div className="flex flex-wrap items-center gap-2">
          {DEMO_ITEMS.map((demo) => {
            const active = media.kind === 'demo' && media.title === demo.title;
            return (
              <button
                key={demo.id}
                type="button"
                onClick={() => onSelectDemo(demo)}
                className={`tv-focusable whitespace-nowrap rounded-md px-3 py-1.5 text-xs font-medium transition-colors ${
                  active
                    ? 'bg-white/10 text-[#FBBF24]'
                    : 'text-zinc-400 hover:bg-white/[0.05] hover:text-zinc-200'
                }`}
              >
                {demo.defaultSubtitleFormat} · {demo.title}
              </button>
            );
          })}
        </div>
      </div>
    </div>
  );
}
