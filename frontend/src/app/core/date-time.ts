const pad = (n: number) => String(n).padStart(2, '0');

// Gli istanti viaggiano in ISO (UTC); un <input type="datetime-local"> vuole l'ora di chi guarda, senza fuso
export function toLocalInput(iso: unknown): string {
  if (iso == null || iso === '') return '';
  const text = String(iso);
  // una data senza ora è la mezzanotte di qui, non di Greenwich
  const d = new Date(/^\d{4}-\d{2}-\d{2}$/.test(text) ? `${text}T00:00` : text);
  if (Number.isNaN(d.getTime())) return '';
  return `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())}T${pad(d.getHours())}:${pad(d.getMinutes())}`;
}

export function fromLocalInput(local: unknown): string {
  if (local == null || local === '') return '';
  const d = new Date(String(local));
  return Number.isNaN(d.getTime()) ? '' : d.toISOString();
}
