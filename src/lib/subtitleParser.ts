import { AssStyle, SubtitleCue, SubtitleFormat, SubtitleTrack } from '../types/kinevo';

function parseAssTime(value: string): number {
  const parts = value.trim().split(':');
  if (parts.length !== 3) return 0;
  const h = Number(parts[0]) || 0;
  const m = Number(parts[1]) || 0;
  const s = Number(parts[2].replace(',', '.')) || 0;
  return h * 3600 + m * 60 + s;
}

function parseSrtTime(value: string): number {
  const normalized = value.trim().replace(',', '.');
  const parts = normalized.split(':');
  if (parts.length === 3) {
    return (Number(parts[0]) || 0) * 3600 + (Number(parts[1]) || 0) * 60 + (Number(parts[2]) || 0);
  }
  if (parts.length === 2) {
    return (Number(parts[0]) || 0) * 60 + (Number(parts[1]) || 0);
  }
  return 0;
}

function assColorToHex(raw: string): string {
  const cleaned = raw.trim().replace(/^&H/i, '').replace(/&$/, '').padStart(8, '0');
  // ASS uses AABBGGRR
  const bb = cleaned.slice(2, 4);
  const gg = cleaned.slice(4, 6);
  const rr = cleaned.slice(6, 8);
  if (/^[0-9a-fA-F]{6}$/.test(rr + gg + bb)) {
    return `#${rr}${gg}${bb}`;
  }
  return '#FFFFFF';
}

function stripAndExtractAssTags(
  rawText: string,
  baseStyle: AssStyle | undefined,
  playResX: number,
  playResY: number,
): {
  text: string;
  alignment: number;
  color: string;
  italic: boolean;
  bold: boolean;
  fontSize?: number;
  position?: { xPct: number; yPct: number };
} {
  let alignment = baseStyle?.alignment ?? 2;
  let color = baseStyle?.primaryColor ?? '#FFFFFF';
  let italic = baseStyle?.italic ?? false;
  let bold = baseStyle?.bold ?? false;
  let fontSize = baseStyle?.fontSize;
  let position: { xPct: number; yPct: number } | undefined;

  const tagMatches = rawText.match(/\{[^}]*\}/g) ?? [];
  for (const block of tagMatches) {
    const anMatch = block.match(/\\an([1-9])/);
    if (anMatch) alignment = Number(anMatch[1]);

    const colorMatch = block.match(/\\(?:1?c)&H([0-9a-fA-F]{6,8})&?/);
    if (colorMatch) color = assColorToHex(colorMatch[1]);

    if (/\\i1\b/.test(block)) italic = true;
    if (/\\i0\b/.test(block)) italic = false;
    if (/\\b1\b/.test(block) || /\\b[6-9]\d{2}\b/.test(block)) bold = true;
    if (/\\b0\b/.test(block) || /\\b[1-4]\d{2}\b/.test(block)) bold = false;

    const fsMatch = block.match(/\\fs(\d+(?:\.\d+)?)/);
    if (fsMatch) fontSize = Number(fsMatch[1]);

    const posMatch = block.match(/\\pos\(\s*([\d.]+)\s*,\s*([\d.]+)\s*\)/);
    if (posMatch && playResX > 0 && playResY > 0) {
      position = {
        xPct: Math.min(92, Math.max(8, (Number(posMatch[1]) / playResX) * 100)),
        yPct: Math.min(92, Math.max(8, (Number(posMatch[2]) / playResY) * 100)),
      };
    }
  }

  const text = rawText
    .replace(/\{[^}]*\}/g, '')
    .replace(/\\N/g, '\n')
    .replace(/\\n/g, '\n')
    .replace(/\\h/g, ' ')
    .trim();

  return { text, alignment, color, italic, bold, fontSize, position };
}

export function parseAssSubtitle(content: string, fileName: string): SubtitleTrack {
  const lines = content.replace(/^\uFEFF/, '').split(/\r?\n/);
  let section = '';
  let playResX = 1920;
  let playResY = 1080;
  const styles: Record<string, AssStyle> = {};
  let eventFormatFields: string[] = [];
  let styleFormatFields: string[] = [];
  const cues: SubtitleCue[] = [];

  for (let i = 0; i < lines.length; i++) {
    const line = lines[i].trim();
    if (!line || line.startsWith(';')) continue;

    if (line.startsWith('[') && line.endsWith(']')) {
      section = line.toLowerCase();
      continue;
    }

    if (section === '[script info]') {
      const rx = line.match(/^PlayResX:\s*(\d+)/i);
      const ry = line.match(/^PlayResY:\s*(\d+)/i);
      if (rx) playResX = Number(rx[1]) || 1920;
      if (ry) playResY = Number(ry[1]) || 1080;
    } else if (section === '[v4+ styles]' || section === '[v4 styles]') {
      if (line.toLowerCase().startsWith('format:')) {
        styleFormatFields = line
          .slice(7)
          .split(',')
          .map((s) => s.trim().toLowerCase());
      } else if (line.toLowerCase().startsWith('style:')) {
        const vals = line.slice(6).split(',');
        const get = (field: string, fallback = '') => {
          const idx = styleFormatFields.indexOf(field);
          return idx >= 0 && vals[idx] !== undefined ? vals[idx].trim() : fallback;
        };
        const name = get('name', 'Default');
        styles[name] = {
          name,
          fontName: get('fontname', 'Plus Jakarta Sans'),
          fontSize: Number(get('fontsize', '54')) || 54,
          primaryColor: assColorToHex(get('primarycolour', '&H00FFFFFF')),
          outlineColor: assColorToHex(get('outlinecolour', '&H00000000')),
          bold: Number(get('bold', '0')) !== 0,
          italic: Number(get('italic', '0')) !== 0,
          alignment: Number(get('alignment', '2')) || 2,
          marginV: Number(get('marginv', '30')) || 30,
        };
      }
    } else if (section === '[events]') {
      if (line.toLowerCase().startsWith('format:')) {
        eventFormatFields = line
          .slice(7)
          .split(',')
          .map((s) => s.trim().toLowerCase());
      } else if (line.toLowerCase().startsWith('dialogue:')) {
        const body = line.slice(9);
        const expectedCols = eventFormatFields.length > 0 ? eventFormatFields.length : 10;
        const parts: string[] = [];
        let cursor = 0;
        for (let c = 0; c < expectedCols - 1; c++) {
          const comma = body.indexOf(',', cursor);
          if (comma === -1) break;
          parts.push(body.slice(cursor, comma));
          cursor = comma + 1;
        }
        parts.push(body.slice(cursor));

        const getIdx = (name: string, fallbackIdx: number) => {
          const found = eventFormatFields.indexOf(name);
          return found >= 0 ? found : fallbackIdx;
        };

        const start = parseAssTime(parts[getIdx('start', 1)] ?? '0:00:00.00');
        const end = parseAssTime(parts[getIdx('end', 2)] ?? '0:00:00.00');
        const styleName = (parts[getIdx('style', 3)] ?? 'Default').trim();
        const rawText = parts[getIdx('text', expectedCols - 1)] ?? '';

        const parsed = stripAndExtractAssTags(rawText, styles[styleName], playResX, playResY);
        if (parsed.text) {
          cues.push({
            id: `ass-${i}`,
            start,
            end,
            text: parsed.text,
            format: fileName.toLowerCase().endsWith('.ssa') ? 'SSA' : 'ASS',
            styleName,
            alignment: parsed.alignment,
            color: parsed.color,
            italic: parsed.italic,
            bold: parsed.bold,
            fontSize: parsed.fontSize,
            position: parsed.position,
          });
        }
      }
    }
  }

  return {
    id: `ext-${Date.now()}`,
    label: `${fileName} (${cues.length} líneas)`,
    language: 'ext',
    format: fileName.toLowerCase().endsWith('.ssa') ? 'SSA' : 'ASS',
    fileName,
    cues,
    styles,
    playResX,
    playResY,
  };
}

export function parseSrtOrVttSubtitle(content: string, fileName: string, format: 'SRT' | 'VTT'): SubtitleTrack {
  const cleaned = content.replace(/^\uFEFF/, '').replace(/^WEBVTT[^\n]*\n+/i, '');
  const blocks = cleaned.split(/\r?\n\r?\n+/);
  const cues: SubtitleCue[] = [];

  blocks.forEach((block, index) => {
    const lines = block.trim().split(/\r?\n/);
    if (lines.length < 2) return;
    const timeLineIdx = lines.findIndex((line) => line.includes('-->'));
    if (timeLineIdx < 0) return;

    const [rawStart, rawEndPart] = lines[timeLineIdx].split('-->');
    const rawEnd = rawEndPart.trim().split(/\s+/)[0];
    const start = parseSrtTime(rawStart);
    const end = parseSrtTime(rawEnd);
    const rawText = lines.slice(timeLineIdx + 1).join('\n');

    const italic = /<i>/i.test(rawText);
    const bold = /<b>/i.test(rawText);
    const colorMatch = rawText.match(/color=["']?(#[0-9a-fA-F]{3,6})["']?/i);
    const text = rawText.replace(/<[^>]+>/g, '').trim();

    if (text && end > start) {
      cues.push({
        id: `${format.toLowerCase()}-${index}`,
        start,
        end,
        text,
        format,
        alignment: 2,
        italic,
        bold,
        color: colorMatch?.[1],
      });
    }
  });

  return {
    id: `ext-${Date.now()}`,
    label: `${fileName} (${cues.length} líneas)`,
    language: 'ext',
    format,
    fileName,
    cues,
  };
}

export function detectAndParseSubtitle(content: string, fileName: string): SubtitleTrack {
  const lower = fileName.toLowerCase();
  if (lower.endsWith('.ass') || lower.endsWith('.ssa') || content.includes('[V4+ Styles]') || content.includes('[Events]')) {
    return parseAssSubtitle(content, fileName);
  }
  if (lower.endsWith('.vtt') || content.trimStart().startsWith('WEBVTT')) {
    return parseSrtOrVttSubtitle(content, fileName, 'VTT');
  }
  return parseSrtOrVttSubtitle(content, fileName, 'SRT');
}

export function formatSubtitleBadge(format: SubtitleFormat): string {
  switch (format) {
    case 'ASS':
      return 'ASS estilizado';
    case 'SSA':
      return 'SSA avanzado';
    case 'PGS':
      return 'PGS bitmap';
    case 'VTT':
      return 'WebVTT';
    default:
      return 'SRT texto';
  }
}
