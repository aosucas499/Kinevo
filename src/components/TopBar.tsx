import { FolderOpen } from 'lucide-react';
import { NavSection } from '../types/kinevo';

interface TopBarProps {
  activeSection: NavSection;
  onNavigate: (section: NavSection) => void;
  onOpenLocalFile: () => void;
}

const NAV_ITEMS: Array<{ id: NavSection; label: string }> = [
  { id: 'home', label: 'Inicio' },
  { id: 'player', label: 'Reproductor' },
  { id: 'network', label: 'Red y Buffer' },
  { id: 'apk', label: 'APK TCL C725' },
];

export function TopBar({ activeSection, onNavigate, onOpenLocalFile }: TopBarProps) {
  return (
    <header className="sticky top-0 z-40 h-16 border-b border-white/[0.08] bg-[#050507]/90 backdrop-blur-md">
      <div className="mx-auto flex h-full max-w-[1380px] items-center justify-between gap-8 px-5 sm:px-8">
        <button
          type="button"
          onClick={() => onNavigate('home')}
          className="tv-focusable whitespace-nowrap shrink-0 rounded-sm font-display text-xl font-bold tracking-tight text-white transition-colors hover:text-[#FBBF24]"
        >
          Kinevo
        </button>

        <nav
          aria-label="Navegación principal"
          className="flex items-center gap-5 overflow-x-auto sm:gap-8"
        >
          {NAV_ITEMS.map((item) => {
            const isActive = activeSection === item.id;
            return (
              <button
                key={item.id}
                type="button"
                onClick={() => onNavigate(item.id)}
                className={`tv-focusable relative whitespace-nowrap shrink-0 py-1.5 text-sm font-medium transition-colors ${
                  isActive ? 'text-white' : 'text-zinc-400 hover:text-zinc-100'
                }`}
              >
                {item.label}
                {isActive && (
                  <span
                    aria-hidden="true"
                    className="absolute inset-x-0 -bottom-[17px] h-[2px] bg-[#F59E0B]"
                  />
                )}
              </button>
            );
          })}
        </nav>

        <button
          type="button"
          onClick={onOpenLocalFile}
          className="tv-focusable inline-flex items-center gap-2 whitespace-nowrap shrink-0 rounded-md bg-[#F59E0B] px-4 py-2 text-xs font-semibold text-[#09090B] transition-colors hover:bg-[#FBBF24] sm:text-sm"
        >
          <FolderOpen className="h-4 w-4" aria-hidden="true" />
          <span className="hidden sm:inline">Abrir vídeo</span>
          <span className="sm:hidden">Abrir</span>
        </button>
      </div>
    </header>
  );
}
