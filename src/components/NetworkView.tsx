import { FormEvent, useMemo, useState } from 'react';
import { Check, HardDrive, Network, Plus, Trash2, Usb, Wifi } from 'lucide-react';
import { BUFFER_PRESETS, evaluateTclHealth } from '../data/defaults';
import { MediaSource, NetworkProtocol, PlayerSettings } from '../types/kinevo';

interface NetworkViewProps {
  settings: PlayerSettings;
  sources: MediaSource[];
  onUpdateSettings: (patch: Partial<PlayerSettings>) => void;
  onSaveSources: (next: MediaSource[]) => void;
  onNotify: (msg: string) => void;
}

const DEFAULT_PORTS: Record<NetworkProtocol, number> = {
  SMB: 445,
  NFS: 2049,
  USB: 0,
  LOCAL: 0,
};

export function NetworkView({
  settings,
  sources,
  onUpdateSettings,
  onSaveSources,
  onNotify,
}: NetworkViewProps) {
  const health = useMemo(() => evaluateTclHealth(settings), [settings]);
  const [formOpen, setFormOpen] = useState(false);
  const [name, setName] = useState('');
  const [protocol, setProtocol] = useState<NetworkProtocol>('NFS');
  const [host, setHost] = useState('192.168.1.40');
  const [sharePath, setSharePath] = useState('/volume1/media');
  const [username, setUsername] = useState('');
  const [notes, setNotes] = useState('');

  const handleAddSource = (e: FormEvent) => {
    e.preventDefault();
    if (!name.trim() || !sharePath.trim()) return;
    const newSource: MediaSource = {
      id: `src-${Date.now()}`,
      name: name.trim(),
      protocol,
      protocolVersion:
        protocol === 'NFS' ? 'NFSv3' : protocol === 'SMB' ? 'SMBv3' : protocol === 'USB' ? 'SAF / exFAT' : 'Local',
      host: protocol === 'USB' || protocol === 'LOCAL' ? 'Local' : host.trim() || '192.168.1.1',
      sharePath: sharePath.trim(),
      port: DEFAULT_PORTS[protocol],
      username: username.trim() || 'invitado',
      notes: notes.trim() || 'Fuente añadida para exportar al proyecto APK.',
      lastChecked: 'Guardado localmente',
    };
    onSaveSources([newSource, ...sources]);
    setName('');
    setNotes('');
    setFormOpen(false);
    onNotify(`Fuente "${newSource.name}" guardada`);
  };

  const handleRemoveSource = (id: string) => {
    onSaveSources(sources.filter((s) => s.id !== id));
    onNotify('Fuente eliminada');
  };

  const statusTone = (status: 'optimal' | 'caution' | 'critical') => {
    if (status === 'critical') return { bar: 'bg-red-500', text: 'text-red-400', label: 'Saturación' };
    if (status === 'caution') return { bar: 'bg-[#F59E0B]', text: 'text-amber-400', label: 'Al límite' };
    return { bar: 'bg-emerald-500', text: 'text-emerald-400', label: 'Estable' };
  };

  const ramTone = statusTone(health.ramStatus);
  const netTone = statusTone(health.networkStatus);
  const networkPct = Math.min(100, Math.round((settings.targetBitrateMbps / health.linkCapMbps) * 100));

  return (
    <div className="mx-auto max-w-[1380px] px-5 pb-20 pt-8 sm:px-8">
      <div className="flex flex-wrap items-end justify-between gap-4 border-b border-white/[0.08] pb-6">
        <div>
          <p className="text-xs font-medium text-[#F59E0B]">Optimización TCL C725 · 2 GB DDR3 RAM</p>
          <h1 className="mt-1 font-display text-3xl font-semibold tracking-tight text-white">
            Red SMB / NFS y control de buffer
          </h1>
          <p className="mt-2 max-w-2xl text-sm text-zinc-400">
            Ajusta la memoria de lectura adelantada y de retroceso para evitar microcortes y cierres por falta de RAM al reproducir archivos pesados y rebobinar.
          </p>
        </div>

        <div className="flex items-center gap-1 rounded-lg border border-white/[0.08] bg-[#0E1014] p-1">
          <button
            type="button"
            onClick={() => onUpdateSettings({ networkLink: 'wifi5' })}
            className={`tv-focusable inline-flex items-center gap-1.5 whitespace-nowrap rounded-md px-3 py-1.5 text-xs font-medium transition-colors ${
              settings.networkLink === 'wifi5'
                ? 'bg-[#F59E0B] text-[#09090B]'
                : 'text-zinc-400 hover:text-white'
            }`}
          >
            <Wifi className="h-3.5 w-3.5" aria-hidden="true" />
            Wi-Fi 5 GHz
          </button>
          <button
            type="button"
            onClick={() => onUpdateSettings({ networkLink: 'ethernet100' })}
            className={`tv-focusable inline-flex items-center gap-1.5 whitespace-nowrap rounded-md px-3 py-1.5 text-xs font-medium transition-colors ${
              settings.networkLink === 'ethernet100'
                ? 'bg-[#F59E0B] text-[#09090B]'
                : 'text-zinc-400 hover:text-white'
            }`}
          >
            <Network className="h-3.5 w-3.5" aria-hidden="true" />
            Ethernet 100
          </button>
        </div>
      </div>

      {/* Presets rápidos */}
      <div className="mt-6 grid gap-3 sm:grid-cols-2 lg:grid-cols-4">
        {BUFFER_PRESETS.map((preset) => {
          const isMatch =
            settings.demuxerMaxMb === preset.patch.demuxerMaxMb &&
            settings.demuxerBackMb === preset.patch.demuxerBackMb;
          return (
            <button
              key={preset.id}
              type="button"
              onClick={() => {
                onUpdateSettings(preset.patch);
                onNotify(`Perfil aplicado: ${preset.label}`);
              }}
              className={`tv-focusable flex flex-col rounded-lg border p-4 text-left transition-colors ${
                isMatch
                  ? 'border-[#F59E0B]/70 bg-[#F59E0B]/[0.06]'
                  : 'border-white/[0.08] bg-[#0B0C10] hover:border-white/25'
              }`}
            >
              <div className="flex items-center justify-between gap-2">
                <span className="font-display text-sm font-semibold text-white">{preset.label}</span>
                {isMatch && <Check className="h-4 w-4 text-[#F59E0B]" aria-hidden="true" />}
              </div>
              <p className="mt-1.5 text-xs leading-relaxed text-zinc-400">{preset.description}</p>
            </button>
          );
        })}
      </div>

      {/* Panel principal: Controles a la izquierda, diagnóstico TCL C725 a la derecha */}
      <div className="mt-8 grid gap-8 lg:grid-cols-12">
        <section className="space-y-6 rounded-xl border border-white/[0.08] bg-[#0B0C10] p-6 lg:col-span-7">
          <h2 className="font-display text-lg font-semibold text-white">
            Parámetros de caché y red
          </h2>

          <div>
            <div className="mb-2 flex justify-between text-sm">
              <span className="text-zinc-300">Bitrate máximo del archivo (pico)</span>
              <span className="font-mono font-medium text-white tabular-nums">
                {settings.targetBitrateMbps} Mbps
              </span>
            </div>
            <input
              type="range"
              min={10}
              max={140}
              step={2}
              value={settings.targetBitrateMbps}
              onChange={(e) => onUpdateSettings({ targetBitrateMbps: Number(e.target.value) })}
              className="kinevo-slider w-full"
            />
          </div>

          <div>
            <div className="mb-2 flex justify-between text-sm">
              <span className="text-zinc-300">Caché adelantada (demuxer-max-bytes)</span>
              <span className="font-mono font-medium text-white tabular-nums">
                {settings.demuxerMaxMb} MiB
              </span>
            </div>
            <input
              type="range"
              min={32}
              max={200}
              step={4}
              value={settings.demuxerMaxMb}
              onChange={(e) => onUpdateSettings({ demuxerMaxMb: Number(e.target.value) })}
              className="kinevo-slider w-full"
            />
            <p className="mt-1 text-xs text-zinc-500">
              Equivale a unos <span className="font-mono text-zinc-300 tabular-nums">{health.forwardWindowSec} segundos</span> por delante al bitrate actual.
            </p>
          </div>

          <div>
            <div className="mb-2 flex justify-between text-sm">
              <span className="text-zinc-300">Caché de rebobinado (demuxer-max-back-bytes)</span>
              <span className="font-mono font-medium text-white tabular-nums">
                {settings.demuxerBackMb} MiB
              </span>
            </div>
            <input
              type="range"
              min={16}
              max={96}
              step={4}
              value={settings.demuxerBackMb}
              onChange={(e) => onUpdateSettings({ demuxerBackMb: Number(e.target.value) })}
              className="kinevo-slider w-full"
            />
            <p className="mt-1 text-xs text-zinc-500">
              Permite retroceder <span className="font-mono text-zinc-300 tabular-nums">{health.rewindWindowSec} segundos</span> al instante sin volver a pedir el bloque al servidor.
            </p>
          </div>

          <div>
            <div className="mb-2 flex justify-between text-sm">
              <span className="text-zinc-300">Prelectura en segundos (readahead)</span>
              <span className="font-mono font-medium text-white tabular-nums">
                {settings.readaheadSeconds} s
              </span>
            </div>
            <input
              type="range"
              min={4}
              max={45}
              step={1}
              value={settings.readaheadSeconds}
              onChange={(e) => onUpdateSettings({ readaheadSeconds: Number(e.target.value) })}
              className="kinevo-slider w-full"
            />
          </div>

          <div className="grid gap-4 border-t border-white/[0.08] pt-5 sm:grid-cols-2">
            <div>
              <p className="mb-2 text-xs text-zinc-400">Protocolo preferido</p>
              <div className="flex gap-2">
                {(['NFS', 'SMB'] as const).map((proto) => (
                  <button
                    key={proto}
                    type="button"
                    onClick={() => onUpdateSettings({ preferredProtocol: proto })}
                    className={`tv-focusable flex-1 rounded-md border py-2 text-xs font-medium transition-colors ${
                      settings.preferredProtocol === proto
                        ? 'border-[#F59E0B] bg-[#F59E0B]/15 text-[#FBBF24]'
                        : 'border-white/10 text-zinc-300 hover:border-white/25'
                    }`}
                  >
                    {proto === 'NFS' ? 'NFSv3 (Menor CPU)' : 'SMBv3'}
                  </button>
                ))}
              </div>
            </div>

            <label className="flex cursor-pointer items-center justify-between gap-3 rounded-md border border-white/[0.08] px-3.5 py-2 text-xs text-zinc-300">
              <span>Reconexión automática tras microcortes</span>
              <input
                type="checkbox"
                checked={settings.autoReconnect}
                onChange={(e) => onUpdateSettings({ autoReconnect: e.target.checked })}
                className="h-4 w-4 accent-[#F59E0B]"
              />
            </label>
          </div>
        </section>

        <section className="flex flex-col justify-between space-y-6 rounded-xl border border-white/[0.08] bg-[#0B0C10] p-6 lg:col-span-5">
          <div className="space-y-6">
            <h2 className="font-display text-lg font-semibold text-white">
              Margen real en TCL C725
            </h2>

            <div>
              <div className="flex items-baseline justify-between text-xs">
                <span className="text-zinc-400">Presupuesto de caché sobre 2 GB DDR3</span>
                <span className={`font-medium ${ramTone.text}`}>
                  {ramTone.label} · <span className="font-mono tabular-nums">{health.totalCacheMb} / 220 MiB</span>
                </span>
              </div>
              <div className="mt-2 h-2 overflow-hidden rounded-full bg-white/10">
                <div
                  className={`h-full transition-all duration-200 ${ramTone.bar}`}
                  style={{ width: `${health.ramBudgetRatio}%` }}
                />
              </div>
              <p className="mt-2 text-xs leading-relaxed text-zinc-400">{health.ramMessage}</p>
            </div>

            <div>
              <div className="flex items-baseline justify-between text-xs">
                <span className="text-zinc-400">Carga sobre enlace físico</span>
                <span className={`font-medium ${netTone.text}`}>
                  {netTone.label} · <span className="font-mono tabular-nums">{settings.targetBitrateMbps} / {health.linkCapMbps} Mbps</span>
                </span>
              </div>
              <div className="mt-2 h-2 overflow-hidden rounded-full bg-white/10">
                <div
                  className={`h-full transition-all duration-200 ${netTone.bar}`}
                  style={{ width: `${networkPct}%` }}
                />
              </div>
              <p className="mt-2 text-xs leading-relaxed text-zinc-400">{health.networkMessage}</p>
            </div>
          </div>

          <div className="border-t border-white/[0.08] pt-5 text-xs leading-relaxed text-zinc-400">
            <p className="font-medium text-zinc-200">Por qué muchos reproductores se saturan en el C725</p>
            <p className="mt-1.5">
              El puerto RJ45 integrado es Fast Ethernet (100 Mbps). Un remux 4K con picos de 110 Mbps se corta aunque la fibra sea rápida. Al combinar <strong className="font-medium text-white">Wi-Fi 5 GHz + NFSv3 + caché partida</strong> los cambios quedan instantáneos.
            </p>
          </div>
        </section>
      </div>

      {/* Fuentes SMB / NFS / USB guardadas */}
      <section className="mt-12">
        <div className="mb-5 flex flex-wrap items-center justify-between gap-4">
          <div>
            <h2 className="font-display text-2xl font-semibold text-white">
              Fuentes de red y USB
            </h2>
            <p className="mt-1 text-sm text-zinc-400">
              Las direcciones se guardan en tu navegador y se incluyen automáticamente en el proyecto Kotlin exportable (sin contraseñas).
            </p>
          </div>
          <button
            type="button"
            onClick={() => setFormOpen((prev) => !prev)}
            className="tv-focusable inline-flex items-center gap-2 rounded-md bg-[#F59E0B] px-4 py-2 text-xs font-semibold text-[#09090B] transition-colors hover:bg-[#FBBF24]"
          >
            <Plus className="h-4 w-4" aria-hidden="true" />
            Añadir fuente
          </button>
        </div>

        {formOpen && (
          <form
            onSubmit={handleAddSource}
            className="mb-6 grid gap-4 rounded-xl border border-[#F59E0B]/40 bg-[#0E1014] p-5 sm:grid-cols-2 lg:grid-cols-3"
          >
            <div>
              <label className="mb-1 block text-xs text-zinc-400">Nombre visible</label>
              <input
                type="text"
                required
                value={name}
                onChange={(e) => setName(e.target.value)}
                placeholder="NAS Salón 4K"
                className="w-full rounded-md border border-white/15 bg-[#050507] px-3 py-2 text-sm text-white placeholder:text-zinc-600 focus:border-[#F59E0B] focus:outline-none"
              />
            </div>
            <div>
              <label className="mb-1 block text-xs text-zinc-400">Protocolo</label>
              <select
                value={protocol}
                onChange={(e) => setProtocol(e.target.value as NetworkProtocol)}
                className="w-full rounded-md border border-white/15 bg-[#050507] px-3 py-2 text-sm text-white focus:border-[#F59E0B] focus:outline-none"
              >
                <option value="NFS">NFS (NFSv3 recomendado)</option>
                <option value="SMB">SMB / Samba (SMBv3)</option>
                <option value="USB">USB externo (exFAT/NTFS)</option>
              </select>
            </div>
            <div>
              <label className="mb-1 block text-xs text-zinc-400">IP o host</label>
              <input
                type="text"
                disabled={protocol === 'USB'}
                value={protocol === 'USB' ? 'Local' : host}
                onChange={(e) => setHost(e.target.value)}
                className="w-full rounded-md border border-white/15 bg-[#050507] px-3 py-2 font-mono text-sm text-white disabled:opacity-50 focus:border-[#F59E0B] focus:outline-none"
              />
            </div>
            <div className="sm:col-span-2 lg:col-span-1">
              <label className="mb-1 block text-xs text-zinc-400">Ruta compartida o carpeta</label>
              <input
                type="text"
                required
                value={sharePath}
                onChange={(e) => setSharePath(e.target.value)}
                placeholder="/volume1/cine"
                className="w-full rounded-md border border-white/15 bg-[#050507] px-3 py-2 font-mono text-sm text-white focus:border-[#F59E0B] focus:outline-none"
              />
            </div>
            <div>
              <label className="mb-1 block text-xs text-zinc-400">Usuario (referencia)</label>
              <input
                type="text"
                value={username}
                onChange={(e) => setUsername(e.target.value)}
                placeholder="solo_lectura"
                className="w-full rounded-md border border-white/15 bg-[#050507] px-3 py-2 text-sm text-white placeholder:text-zinc-600 focus:border-[#F59E0B] focus:outline-none"
              />
            </div>
            <div className="flex items-end gap-2">
              <button
                type="submit"
                className="tv-focusable flex-1 rounded-md bg-[#F59E0B] px-4 py-2 text-xs font-semibold text-[#09090B] hover:bg-[#FBBF24]"
              >
                Guardar fuente
              </button>
              <button
                type="button"
                onClick={() => setFormOpen(false)}
                className="tv-focusable rounded-md border border-white/15 px-3 py-2 text-xs text-zinc-300 hover:text-white"
              >
                Cancelar
              </button>
            </div>
          </form>
        )}

        {sources.length === 0 ? (
          <div className="rounded-xl border border-white/[0.08] bg-[#0B0C10] p-10 text-center">
            <p className="text-sm text-zinc-300">No hay fuentes configuradas todavía.</p>
            <p className="mt-1 text-xs text-zinc-500">Añade tu servidor NFS, carpeta Samba o disco USB para incluirlo en el APK.</p>
          </div>
        ) : (
          <div className="overflow-hidden rounded-xl border border-white/[0.08] bg-[#0B0C10]">
            {sources.map((src, idx) => (
              <div
                key={src.id}
                className={`flex flex-wrap items-center justify-between gap-4 px-5 py-4 ${
                  idx > 0 ? 'border-t border-white/[0.07]' : ''
                }`}
              >
                <div className="flex min-w-0 items-start gap-3.5">
                  <div className="mt-0.5 text-[#F59E0B]">
                    {src.protocol === 'USB' ? (
                      <Usb className="h-5 w-5" aria-hidden="true" />
                    ) : src.protocol === 'NFS' ? (
                      <HardDrive className="h-5 w-5" aria-hidden="true" />
                    ) : (
                      <Network className="h-5 w-5" aria-hidden="true" />
                    )}
                  </div>
                  <div className="min-w-0">
                    <p className="font-display text-base font-semibold text-white">{src.name}</p>
                    <p className="mt-0.5 truncate font-mono text-xs text-zinc-400">
                      {src.protocolVersion} · {src.protocol === 'USB' ? src.sharePath : `${src.host}${src.sharePath.startsWith('/') ? '' : '/'}${src.sharePath}`}
                    </p>
                    <p className="mt-1 text-xs text-zinc-500">{src.notes}</p>
                  </div>
                </div>

                <div className="flex items-center gap-4">
                  <span className="text-xs text-zinc-500">{src.lastChecked}</span>
                  <button
                    type="button"
                    onClick={() => handleRemoveSource(src.id)}
                    className="tv-focusable rounded-md p-2 text-zinc-500 transition-colors hover:bg-red-500/10 hover:text-red-400"
                    aria-label={`Eliminar ${src.name}`}
                  >
                    <Trash2 className="h-4 w-4" />
                  </button>
                </div>
              </div>
            ))}
          </div>
        )}
      </section>
    </div>
  );
}
