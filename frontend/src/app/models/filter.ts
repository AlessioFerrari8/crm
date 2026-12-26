import { TranslationKey } from '../services/i18n';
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

// "colonne native" filtrabili oltre ai FieldDef dinamici
export const NATIVE_FILTER_FIELDS: { key: string; labelKey: TranslationKey }[] = [
  { key: 'title', labelKey: 'filter.native.title' },
  { key: 'status', labelKey: 'filter.native.status' },
  { key: 'createdAt', labelKey: 'filter.native.createdAt' },
  { key: 'updatedAt', labelKey: 'filter.native.updatedAt' }
];
