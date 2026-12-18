import { useEffect, useMemo, useRef, useState } from 'react';
import { ApkStudioView } from './components/ApkStudioView';
import { HomeView } from './components/HomeView';
import { NetworkView } from './components/NetworkView';
import { PlayerView } from './components/PlayerView';
import { TopBar } from './components/TopBar';
import {
  DEFAULT_SETTINGS,
  DEFAULT_SOURCES,
  DEMO_ITEMS,
  evaluateTclHealth,
} from './data/defaults';
import { downloadAndroidTvZip } from './lib/apkGenerator';
import {
  ActiveMedia,
  DemoItem,
  MediaSource,
  NavSection,
  PlayerSettings,
  SubtitleTrack,
} from './types/kinevo';

const SETTINGS_STORAGE_KEY = 'kinevo_tcl_c725_settings_v1';
const SOURCES_STORAGE_KEY = 'kinevo_tcl_c725_sources_v1';

function demoToActiveMedia(demo: DemoItem): ActiveMedia {
  return {
    kind: 'demo',
    title: demo.title,
    subtitle: demo.subtitle,
    poster: demo.image,
    durationSec: demo.durationSec,
    videoSpec: demo.videoSpec,
    bitrateMbps: demo.bitrateMbps,
    audioTracks: demo.audioTracks,
  };
}

function demoToSubtitleTrack(demo: DemoItem): SubtitleTrack {
  return {
    id: `demo-sub-${demo.id}`,
    label: `${demo.defaultSubtitleFormat} · ${demo.title}`,
    language: 'spa',
    format: demo.defaultSubtitleFormat,
    cues: demo.cues,
  };
}

export default function App() {
  const videoInputRef = useRef<HTMLInputElement>(null);
  const activeObjectUrlRef = useRef<string | null>(null);
  const toastTimerRef = useRef<number | null>(null);

  const [section, setSection] = useState<NavSection>('home');
  const [settings, setSettings] = useState<PlayerSettings>(() => {
    try {
      const saved = localStorage.getItem(SETTINGS_STORAGE_KEY);
      return saved ? { ...DEFAULT_SETTINGS, ...JSON.parse(saved) } : DEFAULT_SETTINGS;
    } catch {
      return DEFAULT_SETTINGS;
    }
  });

  const [sources, setSources] = useState<MediaSource[]>(() => {
    try {
      const saved = localStorage.getItem(SOURCES_STORAGE_KEY);
      return saved ? JSON.parse(saved) : DEFAULT_SOURCES;
    } catch {
      return DEFAULT_SOURCES;
    }
  });

  const [media, setMedia] = useState<ActiveMedia>(() => demoToActiveMedia(DEMO_ITEMS[0]));
  const [subtitleTracks, setSubtitleTracks] = useState<SubtitleTrack[]>(() =>
    DEMO_ITEMS.map(demoToSubtitleTrack),
  );
  const [activeSubtitleId, setActiveSubtitleId] = useState<string>(`demo-sub-${DEMO_ITEMS[0].id}`);
  const [selectedAudioId, setSelectedAudioId] = useState<string>(DEMO_ITEMS[0].audioTracks[0].id);
  const [toast, setToast] = useState<string | null>(null);

  const health = useMemo(() => evaluateTclHealth(settings), [settings]);

  useEffect(() => {
    try {
      localStorage.setItem(SETTINGS_STORAGE_KEY, JSON.stringify(settings));
    } catch {
      // Sin almacenamiento disponible
    }
  }, [settings]);

  useEffect(() => {
    try {
      localStorage.setItem(SOURCES_STORAGE_KEY, JSON.stringify(sources));
    } catch {
      // Sin almacenamiento disponible
    }
  }, [sources]);

  useEffect(() => {
    return () => {
      if (activeObjectUrlRef.current) URL.revokeObjectURL(activeObjectUrlRef.current);
      if (toastTimerRef.current) window.clearTimeout(toastTimerRef.current);
    };
  }, []);

  const notify = (msg: string) => {
    setToast(msg);
    if (toastTimerRef.current) window.clearTimeout(toastTimerRef.current);
    toastTimerRef.current = window.setTimeout(() => setToast(null), 2800);
  };

  const handleUpdateSettings = (patch: Partial<PlayerSettings>) => {
    setSettings((prev) => ({ ...prev, ...patch }));
  };

  const handlePlayDemo = (demo: DemoItem) => {
    if (activeObjectUrlRef.current) {
      URL.revokeObjectURL(activeObjectUrlRef.current);
      activeObjectUrlRef.current = null;
    }
    setMedia(demoToActiveMedia(demo));
    setActiveSubtitleId(`demo-sub-${demo.id}`);
    setSelectedAudioId(demo.audioTracks[0]?.id ?? '');
    setSection('player');
    window.scrollTo({ top: 0, behavior: 'smooth' });
  };

  const handleLoadVideoFile = (file: File) => {
    if (activeObjectUrlRef.current) {
      URL.revokeObjectURL(activeObjectUrlRef.current);
    }
    const objectUrl = URL.createObjectURL(file);
    activeObjectUrlRef.current = objectUrl;
    const sizeMb = Math.round(file.size / (1024 * 1024));
    const ext = file.name.split('.').pop()?.toUpperCase() || 'VIDEO';

    setMedia({
      kind: 'local',
      title: file.name.replace(/\.[^/.]+$/, ''),
      src: objectUrl,
      durationSec: 0,
      videoSpec: `${ext} local · ${sizeMb} MB`,
      bitrateMbps: settings.targetBitrateMbps,
      audioTracks: [
        {
          id: 'default-local',
          label: 'Pista principal del archivo',
          language: 'auto',
          codec: ext,
          channels: 'Auto',
          bitrateKbps: 0,
        },
      ],
      fileSizeMb: sizeMb,
      fileName: file.name,
    });
    setSelectedAudioId('default-local');
    setSection('player');
    notify(`Archivo abierto: ${file.name}`);
  };

  const handleAddSubtitleTrack = (track: SubtitleTrack) => {
    setSubtitleTracks((prev) => [track, ...prev]);
    setActiveSubtitleId(track.id);
  };

  const handleQuickDownloadZip = async () => {
    await downloadAndroidTvZip(settings, sources);
    notify('Proyecto Kotlin + libmpv descargado en ZIP');
  };

  return (
    <div className="min-h-screen bg-[#050507] text-[#F4F4F5]">
      <input
        ref={videoInputRef}
        type="file"
        accept="video/*,.mkv,.avi,.mov,.mp4,.webm,.ts,.m2ts"
        className="hidden"
        onChange={(e) => {
          const file = e.target.files?.[0];
          if (file) handleLoadVideoFile(file);
          e.target.value = '';
        }}
      />

      <TopBar
        activeSection={section}
        onNavigate={(next) => {
          setSection(next);
          window.scrollTo({ top: 0, behavior: 'smooth' });
        }}
        onOpenLocalFile={() => videoInputRef.current?.click()}
      />

      <main>
        {section === 'home' && (
          <HomeView
            settings={settings}
            health={health}
            sources={sources}
            onPlayDemo={handlePlayDemo}
            onOpenLocalFile={() => videoInputRef.current?.click()}
            onNavigate={setSection}
            onDownloadZip={handleQuickDownloadZip}
          />
        )}

        {section === 'player' && (
          <PlayerView
            media={media}
            settings={settings}
            subtitleTracks={subtitleTracks}
            activeSubtitleId={activeSubtitleId}
            selectedAudioId={selectedAudioId}
            onUpdateSettings={handleUpdateSettings}
            onSelectSubtitleId={setActiveSubtitleId}
            onAddSubtitleTrack={handleAddSubtitleTrack}
            onSelectAudioId={setSelectedAudioId}
            onLoadVideoFile={handleLoadVideoFile}
            onSelectDemo={handlePlayDemo}
            onBackHome={() => setSection('home')}
            onNotify={notify}
          />
        )}

        {section === 'network' && (
          <NetworkView
            settings={settings}
            sources={sources}
            onUpdateSettings={handleUpdateSettings}
            onSaveSources={setSources}
            onNotify={notify}
          />
        )}

        {section === 'apk' && (
          <ApkStudioView
            settings={settings}
            sources={sources}
            onNotify={notify}
          />
        )}
      </main>

      {toast && (
        <div
          role="status"
          aria-live="polite"
          className="fixed bottom-6 left-1/2 z-50 -translate-x-1/2 whitespace-nowrap rounded-lg border border-white/15 bg-[#12141A]/95 px-4 py-2.5 text-xs font-medium text-white shadow-xl backdrop-blur-md"
        >
          {toast}
        </div>
      )}
    </div>
  );
}
