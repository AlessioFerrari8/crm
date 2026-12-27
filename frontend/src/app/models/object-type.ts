import { Labelled, LabelledType } from '../core/label';

// Sottoinsieme di ObjectType lato backend (entities/ObjectType.java). NB: i getter Lombok dei
// campi boolean `isXxx` vengono serializzati da Jackson SENZA il prefisso `is` (es. il campo Java
// `isEnabled` -> chiave JSON `enabled`, `isSystem` -> `system`) - verificato sulla risposta live
// di GET /api/objects. Stesso discorso sui FieldDef qui sotto.
export interface ObjectType {
  id: string;
  key: string;
  label: string;
  pluralLabel: string;
  // nomi nelle due lingue: si leggono con labelOf e pluralOf (core/label.ts), mai da soli
  labels?: LabelledType['labels'];
  icon: string | null;
  color: string | null;
  system: boolean;
  enabled: boolean;
  // modulo pubblico di lead capture attivo per questo tipo (/f/{key})
  publicForm: boolean;
  sortOrder: number;
  // modulo a cui appartiene
  moduleKey?: string | null;
  // posto nel menu. Assenti con un server più vecchio
  navGroup?: string | null;
  menuVisible?: boolean;
  hasRecords?: boolean;
  fields: FieldDef[];
}

// Porting dell'enum FieldType (entities/FieldType.java) - 39 valori.
export type FieldType =
  | 'TEXT' | 'VARCHAR' | 'LONGTEXT' | 'RICHTEXT'
  | 'NUMBER' | 'INTEGER' | 'BIGINT' | 'DECIMAL' | 'FLOAT' | 'PERCENT' | 'CURRENCY' | 'RATING' | 'DURATION'
  | 'DATE' | 'DATETIME' | 'TIME' | 'TIMESTAMP'
  | 'BOOLEAN'
  | 'SELECT' | 'MULTISELECT' | 'TAGS'
  | 'EMAIL' | 'PHONE' | 'URL' | 'COLOR' | 'ICON' | 'ADDRESS' | 'GEO' | 'JSON' | 'UUID' | 'AUTONUMBER'
  | 'RELATION' | 'FILE' | 'IMAGE' | 'FORMULA' | 'ROLLUP' | 'LOOKUP' | 'USER' | 'STATUS';

// I 39 FieldType in forma di array, per popolare il <select> del "+ Aggiungi campo".
export const FIELD_TYPES: FieldType[] = [
  'TEXT', 'VARCHAR', 'LONGTEXT', 'RICHTEXT',
  'NUMBER', 'INTEGER', 'BIGINT', 'DECIMAL', 'FLOAT', 'PERCENT', 'CURRENCY', 'RATING', 'DURATION',
  'DATE', 'DATETIME', 'TIME', 'TIMESTAMP',
  'BOOLEAN',
  'SELECT', 'MULTISELECT', 'TAGS',
  'EMAIL', 'PHONE', 'URL', 'COLOR', 'ICON', 'ADDRESS', 'GEO', 'JSON', 'UUID', 'AUTONUMBER',
  'RELATION', 'FILE', 'IMAGE', 'FORMULA', 'ROLLUP', 'LOOKUP', 'USER', 'STATUS'
];

export interface FieldOption {
  value: string;
  label: string;
  labels?: Labelled['labels'];
  color?: string;
}

export interface FieldDef {
  id: string;
  key: string;
  label: string;
  labels?: Labelled['labels'];
  type: FieldType;
  description: string | null;
  placeholder: string | null;
  required: boolean;
  showInList: boolean;
  defaultValue: unknown;
  min: number | null;
  max: number | null;
  step: number | null;
  pattern: string | null;
  section: string | null;
  width: string;
  sortOrder: number;
  options: FieldOption[] | null;
  config: Record<string, unknown> | null;
  // booleani serializzati senza prefisso `is`
  filterable: boolean;
  hidden: boolean;
  indexed: boolean;
  readonly: boolean;
  sortable: boolean;
  unique: boolean;
  icon: string | null;
}

// Il campo collega a un tipo spento: non si mostra, il valore resta salvato. `types` sono i tipi accesi, null finché non
// sono arrivati
export function pointsToOff(field: FieldDef, types: ObjectType[] | null): boolean {
  const target = field.config?.['targetObject'];
  return !!target && types !== null && !types.some((t) => t.key === target);
}
