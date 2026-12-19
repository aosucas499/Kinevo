import { useMemo, useState } from 'react';
import { Check, Copy, Download, FileCode2, Info } from 'lucide-react';
import { TCL_C725_SPECS } from '../data/defaults';
import { downloadAndroidTvZip, generateAndroidTvProject } from '../lib/apkGenerator';
import { MediaSource, PlayerSettings } from '../types/kinevo';

interface ApkStudioViewProps {
  settings: PlayerSettings;
  sources: MediaSource[];
  onNotify: (msg: string) => void;
}

export function ApkStudioView({ settings, sources, onNotify }: ApkStudioViewProps) {
  const files = useMemo(
    () => generateAndroidTvProject(settings, sources),
    [settings, sources],
  );

  const [activePath, setActivePath] = useState(files[0].path);
  const [copiedPath, setCopiedPath] = useState<string | null>(null);
  const [downloading, setDownloading] = useState(false);

  const activeFile = files.find((f) => f.path === activePath) ?? files[0];

  const handleCopy = async () => {
    try {
      await navigator.clipboard.writeText(activeFile.content);
      setCopiedPath(activeFile.path);
      onNotify(`Copiado: ${activeFile.label}`);
      window.setTimeout(() => setCopiedPath(null), 1800);
    } catch {
      onNotify('No se pudo acceder al portapapeles');
    }
  };

  const handleDownloadSingle = () => {
    const blob = new Blob([activeFile.content], { type: 'text/plain;charset=utf-8' });
    const url = URL.createObjectURL(blob);
    const a = document.createElement('a');
    a.href = url;
    a.download = activeFile.path.split('/').pop() || 'archivo.txt';
    document.body.appendChild(a);
    a.click();
    document.body.removeChild(a);
    URL.revokeObjectURL(url);
    onNotify(`Descargado: ${a.download}`);
  };

  const handleDownloadZip = async () => {
    setDownloading(true);
    try {
      await downloadAndroidTvZip(settings, sources);
      onNotify('Proyecto Kotlin + libmpv descargado en ZIP');
    } finally {
      setDownloading(false);
    }
  };

  return (
    <div className="mx-auto max-w-[1380px] px-5 pb-20 pt-8 sm:px-8">
      <div className="flex flex-wrap items-end justify-between gap-4 border-b border-white/[0.08] pb-6">
        <div>
          <p className="text-xs font-medium text-[#F59E0B]">Estudio nativo Android TV · Kotlin + libmpv</p>
          <h1 className="mt-1 font-display text-3xl font-semibold tracking-tight text-white">
            Generador del proyecto APK para TCL C725
          </h1>
          <p className="mt-2 max-w-2xl text-sm text-zinc-400">
            Todos los archivos se regeneran en tiempo real con tus ajustes de caché ({settings.demuxerMaxMb} / -{settings.demuxerBackMb} MiB), aceleración <span className="font-mono text-zinc-200">{settings.hwDecMode}</span> y fuentes SMB/NFS/USB.
          </p>
        </div>

        <button
          type="button"
          onClick={handleDownloadZip}
          disabled={downloading}
          className="tv-focusable inline-flex items-center gap-2 rounded-md bg-[#F59E0B] px-5 py-2.5 text-sm font-semibold text-[#09090B] transition-colors hover:bg-[#FBBF24] disabled:opacity-60"
        >
          <Download className="h-4 w-4" aria-hidden="true" />
          {downloading ? 'Empaquetando ZIP…' : 'Descargar proyecto (.zip)'}
        </button>
      </div>

      {/* Nota transparente sobre compilación del binario APK */}
      <div className="mt-6 flex items-start gap-3 rounded-lg border border-white/[0.1] bg-[#0E1014] px-5 py-4 text-sm text-zinc-300">
        <Info className="mt-0.5 h-5 w-5 shrink-0 text-[#F59E0B]" aria-hidden="true" />
        <p className="leading-relaxed">
          Esta versión incluye un <strong>explorador interno directo de USB (<span className="font-mono text-white">/storage/*</span>), SMBv2/v3 y NFSv3</strong> con proxy HTTP local (<span className="font-mono text-white">127.0.0.1</span>) con <span className="font-mono text-white">Range</span>, escáner LAN, auto-subtítulos ASS/SRT y memoria de posición. Al subir el repo a GitHub, Actions compila y publica la APK automáticamente en Releases.
        </p>
      </div>

      {/* Pasos rápidos */}
      <div className="mt-6 grid gap-4 md:grid-cols-3">
        <div className="flex flex-col rounded-lg border border-white/[0.08] bg-[#0B0C10] p-5">
          <p className="font-mono text-xs text-[#F59E0B]">01</p>
          <h2 className="mt-1 font-display text-base font-semibold text-white">Sin copias ni selector externo</h2>
          <p className="mt-1.5 text-xs leading-relaxed text-zinc-400">
            Reproduce SMB (<span className="font-mono text-zinc-200">smbj</span>), NFSv3 (<span className="font-mono text-zinc-200">nfs-client</span>) y discos USB directamente mediante bloques de 256 KB en <span className="font-mono text-zinc-200">127.0.0.1</span>.
          </p>
          <button
            type="button"
            onClick={() => setActivePath('app/src/main/java/tv/kinevo/player/network/LocalRangeProxy.kt')}
            className="tv-focusable mt-auto pt-3 text-left text-xs font-medium text-[#F59E0B] hover:text-[#FBBF24]"
          >
            Ver LocalRangeProxy.kt →
          </button>
        </div>
        <div className="flex flex-col rounded-lg border border-white/[0.08] bg-[#0B0C10] p-5">
          <p className="font-mono text-xs text-[#F59E0B]">02</p>
          <h2 className="mt-1 font-display text-base font-semibold text-white">Publica la APK en Releases</h2>
          <p className="mt-1.5 text-xs leading-relaxed text-zinc-400">
            Cada push a <span className="font-mono text-zinc-200">main</span> o etiqueta <span className="font-mono text-zinc-200">v1.2.0</span> valida que no haya selectores externos y publica la APK con <span className="font-mono text-zinc-200">libmpv 0.4.1</span> y <span className="font-mono text-zinc-200">SHA256SUMS.txt</span>.
          </p>
          <button
            type="button"
            onClick={() => setActivePath('.github/workflows/build-apk.yml')}
            className="tv-focusable mt-auto pt-3 text-left text-xs font-medium text-[#F59E0B] hover:text-[#FBBF24]"
          >
            Ver build-apk.yml →
          </button>
        </div>
        <div className="flex flex-col rounded-lg border border-white/[0.08] bg-[#0B0C10] p-5">
          <p className="font-mono text-xs text-[#F59E0B]">03</p>
          <h2 className="mt-1 font-display text-base font-semibold text-white">Guía lista para usuarios</h2>
          <p className="mt-1.5 text-xs leading-relaxed text-zinc-400">
            Incluye el <span className="font-mono text-zinc-200">README.md</span> con instalación, permiso USB directo en Android TV 11, ajustes TCL C725 y controles del mando.
          </p>
          <button
            type="button"
            onClick={() => setActivePath('README.md')}
            className="tv-focusable mt-auto pt-3 text-left text-xs font-medium text-[#F59E0B] hover:text-[#FBBF24]"
          >
            Ver README.md →
          </button>
        </div>
      </div>

      {/* Navegador de archivos generados + visor de código */}
      <div className="mt-8 grid overflow-hidden rounded-xl border border-white/[0.08] bg-[#0B0C10] lg:grid-cols-12">
        <div className="border-b border-white/[0.08] lg:col-span-4 lg:border-b-0 lg:border-r">
          <div className="border-b border-white/[0.08] px-4 py-3 text-xs font-medium text-zinc-400">
            Archivos del proyecto ({files.length})
          </div>
          <div className="max-h-[540px] divide-y divide-white/[0.05] overflow-y-auto">
            {files.map((file) => {
              const active = file.path === activeFile.path;
              return (
                <button
                  key={file.path}
                  type="button"
                  onClick={() => setActivePath(file.path)}
                  className={`tv-focusable flex w-full items-start gap-2.5 px-4 py-3 text-left transition-colors ${
                    active ? 'bg-[#F59E0B]/10' : 'hover:bg-white/[0.03]'
                  }`}
                >
                  <FileCode2
                    className={`mt-0.5 h-4 w-4 shrink-0 ${active ? 'text-[#F59E0B]' : 'text-zinc-500'}`}
                    aria-hidden="true"
                  />
                  <div className="min-w-0">
                    <p className={`truncate font-mono text-xs font-medium ${active ? 'text-[#FBBF24]' : 'text-zinc-200'}`}>
                      {file.label}
                    </p>
                    <p className="mt-0.5 line-clamp-2 text-[11px] leading-relaxed text-zinc-500">
                      {file.summary}
                    </p>
                  </div>
                </button>
              );
            })}
          </div>
        </div>

        <div className="flex flex-col lg:col-span-8">
          <div className="flex flex-wrap items-center justify-between gap-2 border-b border-white/[0.08] px-4 py-2.5">
            <span className="truncate font-mono text-xs text-zinc-400">{activeFile.path}</span>
            <div className="flex items-center gap-2">
              <button
                type="button"
                onClick={handleCopy}
                className="tv-focusable inline-flex items-center gap-1.5 rounded-md border border-white/10 px-2.5 py-1 text-xs text-zinc-200 hover:border-white/30"
              >
                {copiedPath === activeFile.path ? (
                  <Check className="h-3.5 w-3.5 text-emerald-400" aria-hidden="true" />
                ) : (
                  <Copy className="h-3.5 w-3.5" aria-hidden="true" />
                )}
                Copiar
              </button>
              <button
                type="button"
                onClick={handleDownloadSingle}
                className="tv-focusable inline-flex items-center gap-1.5 rounded-md border border-white/10 px-2.5 py-1 text-xs text-zinc-200 hover:border-white/30"
              >
                <Download className="h-3.5 w-3.5" aria-hidden="true" />
                Archivo
              </button>
            </div>
          </div>

          <pre className="max-h-[500px] flex-1 overflow-auto bg-[#07080A] p-5 font-mono text-xs leading-relaxed text-zinc-200">
            <code>{activeFile.content}</code>
          </pre>
        </div>
      </div>

      {/* Tabla técnica de referencia del TCL C725 */}
      <section className="mt-12">
        <h2 className="mb-4 font-display text-xl font-semibold text-white">
          Especificaciones de referencia — TCL C725
        </h2>
        <div className="overflow-hidden rounded-xl border border-white/[0.08] bg-[#0B0C10]">
          {TCL_C725_SPECS.map((row, idx) => (
            <div
              key={row.label}
              className={`grid gap-1 px-5 py-3 text-sm sm:grid-cols-3 ${
                idx > 0 ? 'border-t border-white/[0.07]' : ''
              }`}
            >
              <span className="text-zinc-400">{row.label}</span>
              <span className="font-mono text-xs text-zinc-100 sm:col-span-2 sm:text-sm">
                {row.value}
              </span>
            </div>
          ))}
        </div>
      </section>
    </div>
  );
}
