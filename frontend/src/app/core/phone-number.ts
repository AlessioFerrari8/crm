// Numeri di telefono per tel: e per wa.me. La forma interna è internazionale (+39...), con il prefisso 39 aggiunto ai
// numeri italiani scritti senza, lo zero dei fissi al suo posto e il 00 iniziale dei numeri esteri trasformato in +.
// Un campo con interno o due numeri vale per il primo numero intero; se non resta un numero abbastanza lungo, null.

const INVISIBLE = /[\u200e\u200f\u202a-\u202e\u2066-\u2069\ufeff]/g;
const WIDE_SPACE = /[\u00a0\u202f]/g;

// il primo numero del testo: inizia alla prima cifra (o al + davanti) e finisce alla prima cosa che non può farne parte
function firstNumber(raw: string): { plus: boolean; digits: string } | null {
  const text = raw.replace(INVISIBLE, '').replace(WIDE_SPACE, ' ');
  let start = -1;
  for (let i = 0; i < text.length; i++) {
    if (text[i] === '+' && /\d/.test(text[i + 1] ?? '')) {
      start = i;
      break;
    }
    if (/\d/.test(text[i])) {
      start = i;
      break;
    }
  }
  if (start < 0) return null;

  let out = '';
  let digits = 0;
  for (let i = start; i < text.length; i++) {
    const ch = text[i];
    if (ch >= '0' && ch <= '9') {
      out += ch;
      digits++;
    } else if (ch === '+') {
      if (i === start) out += '+';
      else break;
    } else if (ch === '\n' || ch === '\r' || ch === ',' || ch === ';' || ch === ':' || ch === '|') {
      break;
    } else if (ch === '-' || ch === '–' || ch === '—') {
      // un trattino staccato dopo un numero già completo separa il numero successivo
      const spaced = /\s/.test(text[i - 1] ?? '') || /\s/.test(text[i + 1] ?? '');
      if (ch !== '-' || (spaced && digits >= 9)) break;
    } else if (ch === '/') {
      // una barra dopo un numero completo separa due numeri; dentro un numero (02/1234567) si toglie
      if (digits >= 9) break;
    } else if (ch === '(' && text[i + 1] === '0' && text[i + 2] === ')' && digits > 0) {
      // lo zero fra parentesi dopo un prefisso estero è quello nazionale e si toglie; dopo +39 o 0039 resta
      const prefix = out.replace('+', '');
      const foreign = out.startsWith('+') ? prefix !== '39' : prefix.startsWith('00') && prefix !== '0039';
      if (foreign) i += 2;
    } else if (/\s/.test(ch)) {
      // gli spazi separano i gruppi di cifre
    } else if (ch === '.' || ch === '(' || ch === ')') {
      // punti e parentesi si tolgono
    } else {
      // lettere (int., interno, tel., ...) e altro chiudono il numero
      break;
    }
  }
  const clean = out.replace('+', '');
  if (!digits || !clean) return null;

  if (out.startsWith('+')) return { plus: true, digits: clean };
  if (clean.startsWith('00')) return { plus: true, digits: clean.slice(2) };
  return { plus: false, digits: clean };
}

export function normalizePhone(raw: string): string | null {
  const found = firstNumber(raw);
  if (!found) return null;
  if (found.plus) {
    // E.164: da 8 a 15 cifre compreso il prefisso internazionale
    if (found.digits.length < 8 || found.digits.length > 15) return null;
    return `+${found.digits}`;
  }
  // scritto senza + ma già con il 39 davanti: 39 seguito da almeno 11 cifre è il prefisso, non un cellulare 39x
  if (found.digits.startsWith('39') && found.digits.length >= 11) {
    if (found.digits.length > 15) return null;
    return `+${found.digits}`;
  }
  // numero nazionale italiano: almeno 7 cifre (prefisso urbano compreso), lo zero iniziale resta
  if (found.digits.length < 7 || found.digits.length > 13) return null;
  return `+39${found.digits}`;
}

export function telHref(raw: string): string | null {
  const number = normalizePhone(raw);
  return number ? `tel:${number}` : null;
}

export function whatsappHref(raw: string): string | null {
  const number = normalizePhone(raw);
  // wa.me vuole solo le cifre, senza il +
  return number ? `https://wa.me/${number.slice(1)}` : null;
}
