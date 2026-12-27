// Legge un importo scritto a mano: "1.234,56", "1234.5", "1,234.56 €". null = campo vuoto, undefined = non è un importo.
// `decimal` è il separatore dei decimali scelto nelle preferenze: decide i casi dubbi, come "1.234"
export function parseAmount(text: string, decimal: string): number | null | undefined {
  const compact = text.replace(/[\s'’]/g, '').replace(/^[A-Z]{3}|[A-Z]{3}$/i, '').replace(/\p{Sc}/gu, '');
  if (!compact) return text.trim() ? undefined : null;

  const [, sign, body] = /^([-+−]?)([\d.,]*\d[\d.,]*)$/.exec(compact) ?? [];
  if (!body) return undefined;

  const mark = decimalMark(body, decimal);
  const [whole, fraction = '', ...rest] = mark ? body.split(mark) : [body];
  if (rest.length > 0 || /[.,]/.test(fraction)) return undefined;
  if (/[.,]/.test(whole) && !/^\d{1,3}(?:\.\d{3})+$|^\d{1,3}(?:,\d{3})+$/.test(whole)) return undefined;

  const n = Number(`${whole.replace(/[.,]/g, '') || '0'}.${fraction || '0'}`);
  return sign && sign !== '+' ? -n : n;
}

// quale dei due segni separa i decimali; null: nessuno, sono tutte migliaia
function decimalMark(body: string, decimal: string): string | null {
  const dot = body.lastIndexOf('.');
  const comma = body.lastIndexOf(',');
  if (dot < 0 && comma < 0) return null;
  if (dot >= 0 && comma >= 0) return dot > comma ? '.' : ',';

  const mark = dot >= 0 ? '.' : ',';
  if (body.indexOf(mark) !== body.lastIndexOf(mark)) return null;
  // uno solo: "1.234" sono migliaia, a meno che il punto sia il separatore dei decimali di chi scrive
  return mark !== decimal && /^[1-9]\d{0,2}[.,]\d{3}$/.test(body) ? null : mark;
}
