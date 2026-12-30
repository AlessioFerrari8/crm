// Esportazioni WhatsApp incollate: righe con data in testa, righe senza data che continuano il messaggio prima.
// Le forme note sono quelle di Android (`30/12/26, 17:32 - Mario: testo`, con o senza AM/PM), di iPhone
// (`[30/12/2026, 17:32:10] Mario: testo`) e del testo copiato da WhatsApp Web, con l'ora prima della data
// (`[17:32, 30/12/2026] Mario: testo`). Giorno e mese si leggono sull'insieme del testo: se un numero supera 12
// decide lui; se nessuno lo fa vale il giorno prima del mese.

export interface PastedMessage {
  at: Date;
  author: string;
  text: string;
}

export interface PastedDay {
  // AAAA-MM-GG
  day: string;
  lastAt: Date;
  // una riga per messaggio: «10:32 Mario: testo»
  text: string;
  messages: PastedMessage[];
}

const DATE = String.raw`(?<d1>\d{1,2})/(?<d2>\d{1,2})/(?<year>\d{2,4})`;
const TIME = String.raw`(?<h>\d{1,2})[:.](?<min>\d{2})(?:[:.](?<sec>\d{2}))?(?:\s*(?<ampm>[AaPp])\.?\s*[Mm]\.?)?`;
const HEADS = [
  String.raw`${DATE},?\s+${TIME}\s+[-–—]\s+`,
  String.raw`\[${DATE},?\s+${TIME}\s*\]\s*`,
  String.raw`\[${TIME},?\s+${DATE}\s*\]\s*`
].map((head) => new RegExp(`^${head}(?<rest>.*)$`));
// autore e testo: i messaggi di sistema non hanno il ":" con lo spazio
const AUTHORED = /^([^:\n]+):(?:\s|$)([\s\S]*)$/;

interface RawMessage {
  d1: number;
  d2: number;
  year: number;
  h: number;
  min: number;
  sec: number;
  ampm?: string;
  author: string;
  text: string;
}

function parseDateLine(line: string): Omit<RawMessage, 'author' | 'text'> & { rest: string } | null {
  const m = HEADS.map((head) => head.exec(line)).find(Boolean)?.groups;
  if (!m) return null;
  const { d1, d2, year, h, min, sec, ampm, rest } = m;
  return {
    d1: Number(d1),
    d2: Number(d2),
    year: Number(year),
    h: Number(h),
    min: Number(min),
    sec: Number(sec ?? 0),
    ampm: ampm?.toLowerCase(),
    rest
  };
}

const pad = (n: number) => String(n).padStart(2, '0');

function hour24(h: number, ampm?: string): number | null {
  if (!ampm) return h >= 0 && h <= 23 ? h : null;
  if (h < 1 || h > 12) return null;
  if (ampm === 'a') return h === 12 ? 0 : h;
  return h === 12 ? 12 : h + 12;
}

export function parseWhatsapp(text: string): PastedDay[] {
  // via i caratteri invisibili che l'esportazione si porta dietro (marcatori di direzione, spazio sottile prima di AM/PM)
  const lines = text
    .replace(/\r\n?/g, '\n')
    .replace(/[\u200e\u200f\u202a-\u202e\u2066-\u2069\ufeff]/g, '')
    .replace(/[\u202f\u00a0]/g, ' ')
    .split('\n');
  while (lines.length > 0 && lines[lines.length - 1].trim() === '') lines.pop();

  const raws: RawMessage[] = [];
  let last: RawMessage | null = null;
  for (const line of lines) {
    const dated = parseDateLine(line);
    if (!dated) {
      // riga senza data: seguito del messaggio prima, se c'era
      if (last) last.text += `\n${line}`;
      continue;
    }
    const { rest, ...date } = dated;
    const m = AUTHORED.exec(rest);
    if (!m) {
      // messaggio di sistema senza autore: si salta, e le sue righe di seguito pure
      last = null;
      continue;
    }
    last = { ...date, author: m[1].trim(), text: m[2] };
    raws.push(last);
  }
  if (raws.length === 0) return [];

  // data: se un primo numero supera 12 è giorno/mese, se è un secondo a superarlo è mese/giorno; altrimenti giorno/mese
  const dayFirst = raws.some((r) => r.d1 > 12) || !raws.some((r) => r.d2 > 12);

  const byDay = new Map<string, PastedMessage[]>();
  for (const raw of raws) {
    const day = dayFirst ? raw.d1 : raw.d2;
    const month = dayFirst ? raw.d2 : raw.d1;
    const year = raw.year < 100 ? 2000 + raw.year : raw.year;
    const hour = hour24(raw.h, raw.ampm);
    if (hour == null || raw.min < 0 || raw.min > 59 || raw.sec < 0 || raw.sec > 59) continue;
    if (month < 1 || month > 12) continue;
    const daysInMonth = new Date(year, month, 0).getDate();
    if (day < 1 || day > daysInMonth) continue;

    const at = new Date(year, month - 1, day, hour, raw.min, raw.sec);
    const key = `${year}-${pad(month)}-${pad(day)}`;
    const list = byDay.get(key) ?? [];
    list.push({ at, author: raw.author, text: raw.text });
    byDay.set(key, list);
  }

  return [...byDay.entries()]
    .sort(([a], [b]) => a.localeCompare(b))
    .map(([day, messages]) => {
      const sorted = [...messages].sort((a, b) => a.at.getTime() - b.at.getTime());
      return {
        day,
        lastAt: sorted[sorted.length - 1].at,
        text: sorted.map((m) => `${pad(m.at.getHours())}:${pad(m.at.getMinutes())} ${m.author}: ${m.text}`).join('\n'),
        messages: sorted
      };
    });
}
