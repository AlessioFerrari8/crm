// Traduzione fra i permessi del server (leggi, scrivi, esegui, ampiezza) e le scelte a parole della pagina Ruoli
import { Permission, Role, UserSummary } from '../../../models/admin';
import { ObjectType } from '../../../models/object-type';

export type Level = 'none' | 'view' | 'edit' | 'run';
export type Reach = 'own' | 'all';

export interface Area {
  id: string;
  // nome già tradotto, come nel menu
  name: string;
  group: 'data' | 'program';
  resources: string[];
  // quelle in cui ha senso "solo i propri"
  scoped: string[];
  // c'è anche qualcosa da avviare o inviare
  runnable: boolean;
}

export const SYSTEM_RESOURCES = ['activity', 'chart', 'campaign', 'time', 'page', 'workflow', 'user', 'apikey', 'module', 'numbering'] as const;
const RUNNABLE = new Set(['campaign', 'workflow', 'apikey']);
// "solo i propri": delle ore si vedono solo le proprie, delle attività si correggono solo quelle registrate da sé
const SCOPED = new Set(['activity', 'time']);
// tipi fuori dal menu che seguono l'area di cui fanno parte; gli altri finiscono negli elenchi di servizio
const PART_OF: Record<string, string> = {
  company: 'customers',
  contact: 'customers',
  communication: 'customers',
  pipeline: 'opportunity',
  digital_asset: 'document',
  reminder: 'task',
  price_book_item: 'price_book'
};

export interface AreaNames {
  customers: string;
  lists: string;
  type: (type: ObjectType) => string;
  system: (resource: string) => string;
}

export function buildAreas(types: ObjectType[], names: AreaNames): Area[] {
  const areas = new Map<string, Area>();
  const add = (id: string, name: string, resource: string) => {
    const area = areas.get(id) ?? { id, name, group: 'data' as const, resources: [], scoped: [], runnable: false };
    area.resources.push(resource);
    area.scoped.push(resource);
    areas.set(id, area);
  };
  const enabled = types.filter((t) => t.enabled);
  const inMenu = new Set(enabled.filter((t) => t.menuVisible !== false).map((t) => t.key));
  for (const type of enabled) {
    const parent = PART_OF[type.key];
    if (parent === 'customers') add(parent, names.customers, type.key);
    else if (inMenu.has(type.key)) add(type.key, names.type(type), type.key);
    else if (parent && inMenu.has(parent)) add(parent, names.type(enabled.find((t) => t.key === parent)!), type.key);
    else add('lists', names.lists, type.key);
  }
  return [
    ...areas.values(),
    ...SYSTEM_RESOURCES.map((r): Area => ({
      id: r,
      name: names.system(r),
      group: 'program',
      resources: [r],
      scoped: SCOPED.has(r) ? [r] : [],
      runnable: RUNNABLE.has(r)
    }))
  ];
}

export type PermissionMap = Record<string, Permission>;

export function toMap(rows: Permission[]): PermissionMap {
  return Object.fromEntries(rows.map((p) => [p.resource, p]));
}

export function rowOf(map: PermissionMap, resource: string): Permission {
  return map[resource] ?? { resource, canRead: false, canWrite: false, canExecute: false, scope: 'ALL' };
}

// null: combinazione che le parole non dicono (si vede e si cambia sotto Avanzate)
export function levelOfRow(p: Permission, runnable: boolean): Level | null {
  const run = runnable && p.canExecute;
  if (!p.canRead) return p.canWrite || run ? null : 'none';
  if (!p.canWrite) return run ? null : 'view';
  return run ? 'run' : 'edit';
}

function common<T>(values: T[]): T | null {
  return values.every((v) => v === values[0]) ? values[0] : null;
}

export function areaLevel(area: Area, map: PermissionMap): Level | null {
  return common(area.resources.map((r) => levelOfRow(rowOf(map, r), area.runnable)));
}

// TEAM per il server vale come ALL
export function areaReach(area: Area, map: PermissionMap): Reach | null {
  return common(area.scoped.map((r): Reach => (rowOf(map, r).scope === 'OWN' ? 'own' : 'all')));
}

export function withLevel(area: Area, map: PermissionMap, level: Level, saved: PermissionMap = map): Permission[] {
  return area.resources.map((r) => {
    const p = rowOf(map, r);
    const write = level === 'edit' || level === 'run';
    // dove non c'è niente da avviare, "esegui" è quello salvato finché si può scrivere: tornare indietro non lascia modifiche
    const execute = area.runnable ? level === 'run' : write && rowOf(saved, r).canExecute;
    return { ...p, canRead: level !== 'none', canWrite: write, canExecute: execute };
  });
}

export function withReach(area: Area, map: PermissionMap, reach: Reach): Permission[] {
  return area.scoped.map((r) => ({ ...rowOf(map, r), scope: reach === 'own' ? 'OWN' : 'ALL' }));
}

export function differs(a: Permission, b: Permission): boolean {
  return a.canRead !== b.canRead || a.canWrite !== b.canWrite || a.canExecute !== b.canExecute || a.scope !== b.scope;
}

// ── chi può cambiare cosa (come RoleGuard sul server, che resta l'arbitro) ──

export interface Actor {
  level: number;
  roleKeys: string[];
  permissions: Permission[];
}

const LEVELS: Record<string, number> = { owner: 2, admin: 1 };

export function actorOf(roleKeys: string[], roles: Role[]): Actor {
  return {
    level: Math.max(0, ...roleKeys.map((k) => LEVELS[k] ?? 0)),
    roleKeys,
    permissions: roles.filter((r) => roleKeys.includes(r.key)).flatMap((r) => r.permissions)
  };
}

// nessuno dà un permesso che non ha, né uno più largo del suo
export function canGive(actor: Actor, wanted: Permission): boolean {
  if (actor.level === LEVELS['owner']) return true;
  const held = actor.permissions.filter((p) => p.resource === wanted.resource);
  return (['canRead', 'canWrite', 'canExecute'] as const).every(
    (action) => !wanted[action] || held.some((h) => h[action] && (h.scope !== 'OWN' || wanted.scope === 'OWN'))
  );
}

export type Lock = 'owner' | 'own' | 'above';

export function lockOf(actor: Actor, role: Role): Lock | null {
  if (role.key === 'owner') return 'owner';
  if (actor.roleKeys.includes(role.key)) return 'own';
  const above = (LEVELS[role.key] ?? 0) > actor.level || !role.permissions.every((p) => canGive(actor, p));
  return above ? 'above' : null;
}

const ORDER = ['owner', 'admin', 'manager', 'agent', 'member', 'viewer'];

export function sortRoles(roles: Role[]): Role[] {
  const rank = (r: Role) => (r.system && ORDER.includes(r.key) ? ORDER.indexOf(r.key) : ORDER.length);
  return [...roles].sort((a, b) => rank(a) - rank(b) || a.label.localeCompare(b.label));
}

export function peopleWith(users: UserSummary[], roleKey: string): number {
  return users.filter((u) => u.isActive && u.roles.includes(roleKey)).length;
}
