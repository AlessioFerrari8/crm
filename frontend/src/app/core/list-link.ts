import { FILTER_OPS, FilterCondition, FilterGroup } from '../models/filter';

// L'indirizzo di una lista filtrata: /o/<tipo>?f=<base64url del json del FilterGroup>.
// Il formato è definitivo: chi ha salvato un link deve poterlo riaprire

// null se non c'è niente da filtrare
export function encodeFilter(filter: FilterGroup): string | null {
  if (filter.conditions.length === 0) return null;
  const bytes = new TextEncoder().encode(JSON.stringify(filter));
  return btoa(String.fromCharCode(...bytes)).replace(/\+/g, '-').replace(/\//g, '_').replace(/=+$/, '');
}

// null se il valore è rovinato
export function decodeFilter(value: string): FilterGroup | null {
  try {
    const binary = atob(value.replace(/-/g, '+').replace(/_/g, '/'));
    const bytes = Uint8Array.from(binary, (c) => c.charCodeAt(0));
    const parsed: unknown = JSON.parse(new TextDecoder().decode(bytes));
    return isGroup(parsed) ? parsed : null;
  } catch {
    return null;
  }
}

export function listLink(type: string, filter: FilterGroup): string {
  const f = encodeFilter(filter);
  return f ? `/o/${type}?f=${f}` : `/o/${type}`;
}

function isGroup(value: unknown): value is FilterGroup {
  const group = value as FilterGroup | null;
  return (
    (group?.combinator === 'and' || group?.combinator === 'or') &&
    Array.isArray(group.conditions) &&
    group.conditions.every((c) => isCondition(c) || isGroup(c))
  );
}

function isCondition(value: unknown): value is FilterCondition {
  const c = value as FilterCondition | null;
  return typeof c?.field === 'string' && FILTER_OPS.some((o) => o.value === c.op);
}
