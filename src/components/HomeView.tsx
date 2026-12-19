import { ArrowRight, Download, Film, FolderOpen, HardDrive, Network, Play } from 'lucide-react';
import { DEMO_ITEMS, KINEVO_IMAGES } from '../data/defaults';
import { DemoItem, MediaSource, NavSection, PlayerSettings, TclHealthEvaluation } from '../types/kinevo';

interface HomeViewProps {
  settings: PlayerSettings;
  health: TclHealthEvaluation;
  sources: MediaSource[];
  onPlayDemo: (demo: DemoItem) => void;
  onOpenLocalFile: () => void;
  onNavigate: (section: NavSection) => void;
  onDownloadZip: () => void;
}

export function HomeView({
  settings,
  health,
  sources,
  onPlayDemo,
  onOpenLocalFile,
  onNavigate,
  onDownloadZip,
}: HomeViewProps) {
  const statusTextColor =
    health.ramStatus === 'critical' || health.networkStatus === 'critical'
      ? 'text-red-400'
      : health.ramStatus === 'caution' || health.networkStatus === 'caution'
        ? 'text-amber-400'
        : 'text-emerald-400';

  return (
    <div className="mx-auto max-w-[1380px] px-5 pb-20 pt-6 sm:px-8 sm:pt-8">
      {/* Hero cinematográfico OLED */}
      <section className="relative overflow-hidden rounded-xl border border-white/[0.08] bg-[#0B0C10]">
        <div className="relative grid min-h-[420px] items-stretch lg:grid-cols-12">
          <div className="relative z-10 flex flex-col justify-center px-6 py-12 sm:px-12 lg:col-span-7 lg:py-16">
            <p className="mb-3 text-xs font-medium tracking-[0.04em] text-[#F59E0B]">
              Android TV · Perfil TCL C725 · Realtek RTD2851
            </p>
            <h1 className="max-w-xl font-display text-4xl font-semibold leading-[1.08] tracking-tight text-white sm:text-5xl">
              Cine privado sin cortes en red ni límites de formato
            </h1>
            <p className="mt-5 max-w-xl text-base leading-relaxed text-zinc-300">
              Reproduce vídeos locales y subtítulos avanzados <strong className="font-medium text-white">ASS, PGS y SRT</strong> al instante, ajusta el buffer <strong className="font-medium text-white">SMB y NFS</strong> para los 2 GB de RAM del TCL C725 y descarga el proyecto nativo listo para compilar tu APK.
            </p>

            <div className="mt-8 flex flex-wrap items-center gap-3">
              <button
                type="button"
                onClick={onOpenLocalFile}
                className="tv-focusable inline-flex items-center gap-2 whitespace-nowrap rounded-md bg-[#F59E0B] px-5 py-3 text-sm font-semibold text-[#09090B] transition-colors hover:bg-[#FBBF24]"
              >
                <FolderOpen className="h-4 w-4" aria-hidden="true" />
                Abrir vídeo local
              </button>
              <button
                type="button"
                onClick={() => onPlayDemo(DEMO_ITEMS[0])}
                className="tv-focusable inline-flex items-center gap-2 whitespace-nowrap rounded-md border border-white/15 bg-white/[0.04] px-5 py-3 text-sm font-medium text-white transition-colors hover:border-white/30 hover:bg-white/[0.08]"
              >
                <Play className="h-4 w-4" aria-hidden="true" />
                Probar reproductor
              </button>
              <button
                type="button"
                onClick={onDownloadZip}
                className="tv-focusable inline-flex items-center gap-2 whitespace-nowrap px-3 py-3 text-sm font-medium text-zinc-300 underline decoration-white/20 underline-offset-4 transition-colors hover:text-[#FBBF24] hover:decoration-[#F59E0B]"
              >
                <Download className="h-4 w-4" aria-hidden="true" />
                Proyecto APK (.zip)
              </button>
            </div>
          </div>

          <div className="relative min-h-[260px] lg:col-span-5 lg:min-h-full">
            <div className="absolute inset-0 bg-gradient-to-br from-zinc-900 via-[#0E1014] to-black" />
            <img
              src={KINEVO_IMAGES.hero}
              alt="Sala de cine minimalista OLED con haz de luz ámbar"
              referrerPolicy="no-referrer"
              className="relative h-full w-full object-cover"
            />
            <div
              aria-hidden="true"
              className="absolute inset-0 bg-gradient-to-r from-[#0B0C10] via-[#0B0C10]/40 to-transparent"
            />
            <div
              aria-hidden="true"
              className="absolute inset-0 bg-gradient-to-t from-[#0B0C10] via-transparent to-transparent lg:hidden"
            />
          </div>
        </div>
      </section>

      {/* Franja de estado real del perfil TCL C725 */}
      <section className="mt-8 grid gap-px overflow-hidden rounded-xl border border-white/[0.08] bg-white/[0.08] sm:grid-cols-2 lg:grid-cols-4">
        <div className="bg-[#0B0C10] px-6 py-5">
          <p className="text-xs text-zinc-400">Caché asignada (RAM 2 GB)</p>
          <p className="mt-1.5 font-mono text-xl font-medium text-white tabular-nums">
            {health.totalCacheMb} MB
          </p>
          <p className={`mt-1 text-xs ${statusTextColor}`}>{health.overallLabel}</p>
        </div>
        <div className="bg-[#0B0C10] px-6 py-5">
          <p className="text-xs text-zinc-400">Ventana de rebobinado</p>
          <p className="mt-1.5 font-mono text-xl font-medium text-white tabular-nums">
            -{health.rewindWindowSec}s / +{health.forwardWindowSec}s
          </p>
          <p className="mt-1 text-xs text-zinc-400">
            {settings.networkLink === 'ethernet100' ? 'Ethernet 100 Mbps' : 'Wi-Fi 5 GHz (802.11ac)'}
          </p>
        </div>
        <div className="bg-[#0B0C10] px-6 py-5">
          <p className="text-xs text-zinc-400">Aceleración por hardware</p>
          <p className="mt-1.5 font-mono text-xl font-medium text-white">{settings.hwDecMode}</p>
          <p className="mt-1 text-xs text-zinc-400">
            {settings.audioOutput === 'earc-passthrough' ? 'Salida HDMI eARC' : 'Salida PCM / ARC'}
          </p>
        </div>
        <div className="bg-[#0B0C10] px-6 py-5">
          <p className="text-xs text-zinc-400">Fuentes configuradas</p>
          <p className="mt-1.5 font-mono text-xl font-medium text-white tabular-nums">
            {sources.length}
          </p>
          <button
            type="button"
            onClick={() => onNavigate('network')}
            className="tv-focusable mt-1 inline-flex items-center gap-1 text-xs font-medium text-[#F59E0B] hover:text-[#FBBF24]"
          >
            Ajustar SMB / NFS / USB
            <ArrowRight className="h-3 w-3" aria-hidden="true" />
          </button>
        </div>
      </section>

      {/* Escenarios de prueba de subtítulos avanzados */}
      <section className="mt-14">
        <div className="mb-6 flex flex-wrap items-end justify-between gap-4">
          <div>
            <h2 className="font-display text-2xl font-semibold tracking-tight text-white">
              Pruebas rápidas de subtítulos y reproducción
            </h2>
            <p className="mt-1 text-sm text-zinc-400">
              Abre cualquier escena para probar el OSD con mando, rebobinado en caché y renderizado ASS, PGS o SRT.
            </p>
          </div>
          <button
            type="button"
            onClick={() => onNavigate('player')}
            className="tv-focusable inline-flex items-center gap-1.5 text-sm font-medium text-zinc-300 transition-colors hover:text-[#FBBF24]"
          >
            Ir al reproductor
            <ArrowRight className="h-4 w-4" aria-hidden="true" />
          </button>
        </div>

        <div className="grid gap-6 md:grid-cols-3">
          {DEMO_ITEMS.map((demo) => (
            <button
              key={demo.id}
              type="button"
              onClick={() => onPlayDemo(demo)}
              className="tv-focusable group flex flex-col overflow-hidden rounded-xl border border-white/[0.08] bg-[#0B0C10] text-left transition-all duration-200 hover:-translate-y-0.5 hover:border-[#F59E0B]/50"
            >
              <div className="relative aspect-video w-full overflow-hidden bg-zinc-950">
                <img
                  src={demo.image}
                  alt={demo.title}
                  referrerPolicy="no-referrer"
                  className="h-full w-full object-cover transition-transform duration-300 group-hover:scale-[1.03]"
                />
                <div
                  aria-hidden="true"
                  className="absolute inset-0 bg-gradient-to-t from-[#0B0C10] via-[#0B0C10]/20 to-transparent"
                />
                <div className="absolute bottom-3 left-4 flex items-center gap-2 text-xs font-medium text-[#FBBF24]">
                  <Play className="h-3.5 w-3.5 fill-current" aria-hidden="true" />
                  <span>{demo.defaultSubtitleFormat}</span>
                  <span aria-hidden="true" className="text-white/40">
                    ·
                  </span>
                  <span className="font-mono text-zinc-200 tabular-nums">{demo.bitrateMbps} Mbps</span>
                </div>
              </div>

              <div className="flex flex-1 flex-col p-5">
                <h3 className="font-display text-lg font-semibold text-white transition-colors group-hover:text-[#FBBF24]">
                  {demo.title}
                </h3>
                <p className="mt-1.5 text-sm leading-relaxed text-zinc-400">{demo.subtitle}</p>
                <div className="mt-auto pt-4 text-xs text-zinc-500">
                  {demo.videoSpec}
                </div>
              </div>
            </button>
          ))}
        </div>
      </section>

      {/* Accesos de arquitectura */}
      <section className="mt-14 grid gap-8 border-t border-white/[0.08] pt-10 lg:grid-cols-3">
        <div>
          <Film className="h-5 w-5 text-[#F59E0B]" aria-hidden="true" />
          <h3 className="mt-3 font-display text-lg font-semibold text-white">
            Motor libmpv universal
          </h3>
          <p className="mt-2 text-sm leading-relaxed text-zinc-400">
            El proyecto APK nativo integra FFmpeg y libass para abrir MKV, MP4, AVI, TS, M2TS y subtítulos ASS/SSA/PGS sin depender del reproductor limitado del televisor.
          </p>
        </div>
        <div>
          <Network className="h-5 w-5 text-[#F59E0B]" aria-hidden="true" />
          <h3 className="mt-3 font-display text-lg font-semibold text-white">
            Red SMBv3 y NFSv3 estable
          </h3>
          <p className="mt-2 text-sm leading-relaxed text-zinc-400">
            El buffer dividido adelante y atrás permite rebobinar sin vaciar la sesión de red, respetando el techo físico de 100 Mbps del Ethernet y los 2 GB DDR3 del C725.
          </p>
        </div>
        <div>
          <HardDrive className="h-5 w-5 text-[#F59E0B]" aria-hidden="true" />
          <h3 className="mt-3 font-display text-lg font-semibold text-white">
            USB local y compilación APK
          </h3>
          <p className="mt-2 text-sm leading-relaxed text-zinc-400">
            Incluye explorador interno directo para discos USB (<span className="font-mono text-zinc-200">/storage/*</span>) y un flujo de GitHub Actions blindado que genera la APK v1.3.0 en Releases sin selectores externos.
          </p>
        </div>
      </section>
    </div>
  );
}
