// Quello che si stava scrivendo su un record, un modulo per scheda del compositore: l'ultimo toccato è l'ultimo. Sta nel
// browser finché non si salva. La chiave porta anche la persona: sullo stesso computer un collega non deve ritrovarselo
export type Draft = Record<string, object>;

export function draftKey(userId: string, recordId: string): string {
  return `timeline-draft:${userId}:${recordId}`;
}

export function readDraft(key: string): Draft {
  try {
    return (JSON.parse(localStorage.getItem(key) ?? '{}') as Draft | null) ?? {};
  } catch {
    return {};
  }
}

// `form` null: quella scheda non ha più niente da tenere
export function keepDraft(key: string, tab: string, form: object | null): void {
  const { [tab]: _, ...others } = readDraft(key);
  const draft = form ? { ...others, [tab]: form } : others;
  try {
    if (Object.keys(draft).length === 0) localStorage.removeItem(key);
    else localStorage.setItem(key, JSON.stringify(draft));
  } catch {
    // memoria piena o spenta: si scrive lo stesso, senza bozza
  }
}
