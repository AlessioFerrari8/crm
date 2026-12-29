import { TranslationKey } from '../services/i18n';
import { FieldDef, FieldOption, FieldType } from './object-type';
// Modello dei filtri allineato AL NOSTRO backend (RecordFilterCompiler):
// - la condizione foglia ha chiavi { field, op, value, value2 } (NB: `op`, non `operator`)
// - il gruppo ha `combinator` ("and"/"or", il backend lo confronta case-insensitive)
// - operatori supportati = esattamente quelli dello switch in RecordFilterCompiler
export type FilterOp =
  | 'eq' | 'ne'
  | 'contains' | 'startsWith' | 'endsWith'
  | 'gt' | 'gte' | 'lt' | 'lte'
  | 'between' | 'in' | 'nin'
  | 'isEmpty' | 'isNotEmpty';

export interface FilterCondition {
  field: string;
  op: FilterOp;
  value?: unknown;
  value2?: unknown; // solo per `between`
}

export interface FilterGroup {
  combinator: 'and' | 'or';
  conditions: (FilterCondition | FilterGroup)[];
}

// etichette per la UI del filter builder
export const FILTER_OPS: { value: FilterOp; labelKey: TranslationKey | null; symbol?: string }[] = [
  { value: 'eq', labelKey: null, symbol: '=' },
  { value: 'ne', labelKey: null, symbol: '≠' },
  { value: 'contains', labelKey: 'filter.op.contains' },
  { value: 'startsWith', labelKey: 'filter.op.startsWith' },
  { value: 'endsWith', labelKey: 'filter.op.endsWith' },
  { value: 'gt', labelKey: null, symbol: '>' },
  { value: 'gte', labelKey: null, symbol: '≥' },
  { value: 'lt', labelKey: null, symbol: '<' },
  { value: 'lte', labelKey: null, symbol: '≤' },
  { value: 'between', labelKey: 'filter.op.between' },
  { value: 'in', labelKey: 'filter.op.in' },
  { value: 'nin', labelKey: 'filter.op.nin' },
  { value: 'isEmpty', labelKey: 'filter.op.isEmpty' },
  { value: 'isNotEmpty', labelKey: 'filter.op.isNotEmpty' }
];

// operatori che non richiedono un valore
export const NO_VALUE_OPS: FilterOp[] = ['isEmpty', 'isNotEmpty'];

// le famiglie di confronti che il backend sa fare senza errori
export type FilterKind = 'text' | 'number' | 'date' | 'boolean' | 'list' | 'select';

export interface FilterField {
  key: string;
  label: string;
  kind: FilterKind;
  // campo utente o proprietario: si può filtrare con "io" ($me)
  me?: boolean;
  // campo utente: si sceglie dall'elenco delle persone, oppure "io"
  user?: boolean;
  // scelte con etichetta (STATUS/SELECT): il filtro manda il valore, lo schermo mostra l'etichetta
  options?: FieldOption[];
  // campo collegamento: si sceglie cercando la scheda del tipo indicato
  field?: FieldDef;
  // tipo di input HTML quando non basta la famiglia (es. TIME)
  input?: 'number' | 'date' | 'time';
}

// "colonne native" filtrabili oltre ai FieldDef dinamici
export const NATIVE_FILTER_FIELDS: { key: string; labelKey: TranslationKey; kind: FilterKind; me?: boolean }[] = [
  { key: 'title', labelKey: 'filter.native.title', kind: 'text' },
  { key: 'status', labelKey: 'filter.native.status', kind: 'text' },
  { key: 'ownerId', labelKey: 'filter.native.ownerId', kind: 'list', me: true },
  { key: 'createdAt', labelKey: 'filter.native.createdAt', kind: 'date' },
  { key: 'updatedAt', labelKey: 'filter.native.updatedAt', kind: 'date' }
];

// FieldType -> famiglia di confronto (stesse famiglie di castFor/compileContained in RecordFilterCompiler)
export function filterKindOf(type: FieldType): FilterKind {
  switch (type) {
    case 'NUMBER': case 'INTEGER': case 'BIGINT': case 'DECIMAL': case 'FLOAT':
    case 'PERCENT': case 'CURRENCY': case 'RATING': case 'DURATION': case 'AUTONUMBER':
    case 'TIMESTAMP':
      return 'number';
    case 'DATE': case 'DATETIME': case 'TIME':
      return 'date';
    case 'BOOLEAN':
      return 'boolean';
    case 'SELECT': case 'STATUS':
      return 'select';
    case 'RELATION': case 'LOOKUP': case 'USER': case 'MULTISELECT': case 'TAGS':
      return 'list';
    default:
      return 'text';
  }
}

const OPS_BY_KIND: Record<FilterKind, FilterOp[]> = {
  text: ['eq', 'ne', 'contains', 'startsWith', 'endsWith', 'in', 'nin', 'isEmpty', 'isNotEmpty'],
  number: ['eq', 'ne', 'gt', 'gte', 'lt', 'lte', 'between', 'in', 'nin', 'isEmpty', 'isNotEmpty'],
  date: ['eq', 'ne', 'gt', 'gte', 'lt', 'lte', 'between', 'in', 'nin', 'isEmpty', 'isNotEmpty'],
  boolean: ['eq', 'ne', 'isEmpty', 'isNotEmpty'],
  list: ['eq', 'ne', 'in', 'nin', 'isEmpty', 'isNotEmpty'],
  select: ['eq', 'ne', 'in', 'nin', 'isEmpty', 'isNotEmpty']
};

export function opsForKind(kind: FilterKind): FilterOp[] {
  return OPS_BY_KIND[kind];
}

export function defaultOpForKind(kind: FilterKind): FilterOp {
  return kind === 'text' ? 'contains' : 'eq';
}

export type FilterOpShape = 'none' | 'list' | 'range' | 'scalar';

export function opShape(op: FilterOp): FilterOpShape {
  if (NO_VALUE_OPS.includes(op)) return 'none';
  if (op === 'in' || op === 'nin') return 'list';
  if (op === 'between') return 'range';
  return 'scalar';
}

// senza le condizioni ancora a metà: il server rifiuta un confronto a cui manca il valore
export function completeFilter(group: FilterGroup): FilterGroup {
  const conditions = group.conditions
    .map((c) => ('combinator' in c ? completeFilter(c) : c))
    .filter((c) => ('combinator' in c ? c.conditions.length > 0 : isComplete(c)));
  return { ...group, conditions };
}

function isComplete(c: FilterCondition): boolean {
  const missing = (v: unknown) => v == null || v === '' || (Array.isArray(v) && v.length === 0);
  if (opShape(c.op) === 'none') return true;
  if (missing(c.value)) return false;
  return c.op !== 'between' || Array.isArray(c.value) || !missing(c.value2);
}
