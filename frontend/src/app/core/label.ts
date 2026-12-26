import { currentLang, Lang } from '../services/i18n';

type Names = { one: string; many: string };

// Un tipo, un campo o un'opzione. `labels` ha i nomi nelle due lingue (per un tipo: singolare e plurale);
// `label` è il nome unico di un server più vecchio, o quello scritto dall'utente
export interface Labelled {
  label: string;
  labels?: Partial<Record<Lang, string | Names>> | null;
}

export interface LabelledType extends Labelled {
  pluralLabel: string;
}

// nome nella lingua scelta. Senza definizione torna vuoto: labelOf(tipo()) || 'ripiego'
export function labelOf(def: Labelled | null | undefined): string {
  if (!def) return '';
  const name = def.labels?.[currentLang()];
  return (typeof name === 'string' ? name : name?.one) || def.label;
}

export function pluralOf(type: LabelledType | null | undefined): string {
  if (!type) return '';
  const name = type.labels?.[currentLang()];
  return (typeof name === 'object' && name?.many) || type.pluralLabel;
}
