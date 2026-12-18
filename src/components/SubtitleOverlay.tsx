import { SubtitleCue } from '../types/kinevo';

interface SubtitleOverlayProps {
  cues: SubtitleCue[];
  currentTimeSec: number;
  delayMs: number;
  scalePct: number;
  marginPct: number;
  overrideAssStyles: boolean;
  osdVisible: boolean;
}

function getAlignmentClasses(alignment: number): string {
  switch (alignment) {
    case 1:
      return 'items-end justify-start text-left';
    case 3:
      return 'items-end justify-end text-right';
    case 4:
      return 'items-center justify-start text-left';
    case 5:
      return 'items-center justify-center text-center';
    case 6:
      return 'items-center justify-end text-right';
    case 7:
      return 'items-start justify-start text-left';
    case 8:
      return 'items-start justify-center text-center';
    case 9:
      return 'items-start justify-end text-right';
    case 2:
    default:
      return 'items-end justify-center text-center';
  }
}

export function SubtitleOverlay({
  cues,
  currentTimeSec,
  delayMs,
  scalePct,
  marginPct,
  overrideAssStyles,
  osdVisible,
}: SubtitleOverlayProps) {
  const effectiveTime = currentTimeSec - delayMs / 1000;
  const activeCues = cues.filter((cue) => effectiveTime >= cue.start && effectiveTime <= cue.end);

  if (activeCues.length === 0) return null;

  const bottomOffsetPct = osdVisible ? Math.max(marginPct, 17) : marginPct;
  const scaleFactor = scalePct / 100;

  return (
    <div
      className="pointer-events-none absolute inset-0 z-20 overflow-hidden"
      aria-live="off"
    >
      {activeCues.map((cue) => {
        const isPgs = cue.format === 'PGS';
        const isAss = cue.format === 'ASS' || cue.format === 'SSA';
        const useAssStyling = isAss && !overrideAssStyles;
        const alignment = useAssStyling ? cue.alignment ?? 2 : 2;
        const isTop = alignment >= 7;
        const isBottom = alignment <= 3;

        if (useAssStyling && cue.position) {
          return (
            <div
              key={cue.id}
              style={{
                left: `${cue.position.xPct}%`,
                top: `${cue.position.yPct}%`,
                transform: 'translate(-50%, -50%)',
                color: cue.color || '#FFFFFF',
                fontSize: `${Math.max(14, (cue.fontSize ? Math.min(34, cue.fontSize * 0.45) : 22) * scaleFactor)}px`,
                fontStyle: cue.italic ? 'italic' : 'normal',
                fontWeight: cue.bold ? 700 : 500,
              }}
              className="subtitle-ass-stroke absolute max-w-[82%] whitespace-pre-line text-center leading-snug"
            >
              {cue.text}
            </div>
          );
        }

        const baseSizePx = isPgs ? 21 : cue.fontSize && useAssStyling ? Math.min(30, Math.max(15, cue.fontSize * 0.46)) : 22;

        return (
          <div
            key={cue.id}
            style={{
              paddingBottom: isBottom ? `${bottomOffsetPct}%` : undefined,
              paddingTop: isTop ? '6%' : undefined,
              paddingLeft: '6%',
              paddingRight: '6%',
            }}
            className={`absolute inset-0 flex ${getAlignmentClasses(alignment)}`}
          >
            <div
              style={{
                fontSize: `clamp(15px, ${((baseSizePx * scaleFactor) / 10).toFixed(2)}vw, ${Math.round(42 * scaleFactor)}px)`,
                color: isPgs ? '#E5E7EB' : useAssStyling && cue.color ? cue.color : '#F8FAFC',
                fontStyle: useAssStyling && cue.italic ? 'italic' : 'normal',
                fontWeight: isPgs ? 600 : useAssStyling && cue.bold ? 700 : 500,
              }}
              className={`max-w-[78%] whitespace-pre-line leading-snug tracking-[0.01em] ${
                isPgs ? 'subtitle-pgs-bitmap' : 'subtitle-ass-stroke'
              }`}
            >
              {cue.text}
            </div>
          </div>
        );
      })}
    </div>
  );
}
