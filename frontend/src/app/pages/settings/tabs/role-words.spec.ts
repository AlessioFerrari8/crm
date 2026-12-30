import { describe, expect, it } from 'vitest';

import { Permission, PermScope, Role } from '../../../models/admin';
import { ObjectType } from '../../../models/object-type';
import { actorOf, areaLevel, areaReach, buildAreas, canGive, differs, lockOf, rowOf, toMap, withLevel, withReach } from './role-words';

const type = (key: string, menuVisible = true) => ({ key, enabled: true, menuVisible }) as ObjectType;
const names = { customers: 'Clienti', lists: 'Elenchi', type: (t: ObjectType) => t.key, system: (r: string) => r };
const areas = buildAreas(
  [type('company'), type('contact'), type('quote'), type('price_book'), type('price_book_item', false), type('vat_rate', false)],
  names
);
const area = (id: string) => areas.find((a) => a.id === id)!;
const row = (resource: string, flags: string, scope: PermScope = 'ALL'): Permission => ({
  resource,
  canRead: flags.includes('r'),
  canWrite: flags.includes('w'),
  canExecute: flags.includes('x'),
  scope
});
const role = (key: string, permissions: Permission[]): Role => ({ id: key, key, label: key, system: true, permissions });

describe('aree del programma', () => {
  it('raggruppa come il menu', () => {
    expect(area('customers').resources).toEqual(['company', 'contact']);
    expect(area('price_book').resources).toEqual(['price_book', 'price_book_item']);
    expect(area('lists').resources).toEqual(['vat_rate']);
    expect(area('campaign').scoped).toEqual([]);
    expect(area('activity').scoped).toEqual(['activity']);
  });
});

describe('dai permessi alle parole e ritorno', () => {
  const cases = ['', 'r', 'rw', 'rwx'];

  it('riscrivere la scelta letta non cambia niente', () => {
    for (const a of areas) {
      for (const flags of cases) {
        for (const scope of ['OWN', 'ALL', 'TEAM'] as PermScope[]) {
          const map = toMap(a.resources.map((r) => row(r, flags, scope)));
          const level = areaLevel(a, map)!;
          expect(withLevel(a, map, level).filter((p) => differs(p, rowOf(map, p.resource)))).toEqual([]);
        }
      }
    }
  });

  it('dice la scelta a parole', () => {
    const quote = area('quote');
    expect(areaLevel(quote, {})).toBe('none');
    expect(areaLevel(quote, toMap([row('quote', 'r')]))).toBe('view');
    expect(areaLevel(quote, toMap([row('quote', 'rwx')]))).toBe('edit');
    expect(areaLevel(area('campaign'), toMap([row('campaign', 'rwx')]))).toBe('run');
    expect(areaReach(quote, toMap([row('quote', 'r', 'TEAM')]))).toBe('all');
  });

  it('segnala le combinazioni che le parole non dicono', () => {
    expect(areaLevel(area('quote'), toMap([row('quote', 'w')]))).toBeNull();
    expect(areaLevel(area('customers'), toMap([row('company', 'rw'), row('contact', 'r')]))).toBeNull();
    expect(areaReach(area('customers'), toMap([row('company', 'r', 'OWN'), row('contact', 'r')]))).toBeNull();
  });

  it('scrive i permessi della scelta su tutte le risorse dell\'area', () => {
    const customers = area('customers');
    expect(withLevel(customers, {}, 'edit')).toEqual([row('company', 'rw'), row('contact', 'rw')]);
    expect(withLevel(customers, toMap([row('company', 'rwx')]), 'view')[0]).toEqual(row('company', 'r'));
    expect(withReach(customers, {}, 'own').map((p) => p.scope)).toEqual(['OWN', 'OWN']);
    const saved = toMap([row('quote', 'rwx')]);
    const lowered = toMap(withLevel(area('quote'), saved, 'view', saved));
    expect(withLevel(area('quote'), lowered, 'edit', saved)).toEqual([row('quote', 'rwx')]);
    expect(withLevel(area('workflow'), {}, 'run')).toEqual([row('workflow', 'rwx')]);
  });
});

describe('chi può cambiare cosa', () => {
  const roles = [
    role('owner', [row('quote', 'rwx')]),
    role('admin', [row('quote', 'rwx')]),
    role('manager', [row('quote', 'rw', 'OWN')]),
    role('viewer', [row('quote', 'r')])
  ];

  it('spiega perché un ruolo è fermo', () => {
    const manager = actorOf(['manager'], roles);
    expect(lockOf(actorOf(['owner'], roles), roles[0])).toBe('owner');
    expect(lockOf(manager, roles[2])).toBe('own');
    expect(lockOf(manager, roles[1])).toBe('above');
    // vede tutti, lui solo i propri
    expect(lockOf(manager, roles[3])).toBe('above');
    expect(lockOf(actorOf(['admin'], roles), roles[2])).toBeNull();
  });

  it('non lascia dare più di quel che si ha', () => {
    const manager = actorOf(['manager'], roles);
    expect(canGive(manager, row('quote', 'rw', 'OWN'))).toBe(true);
    expect(canGive(manager, row('quote', 'r'))).toBe(false);
    expect(canGive(actorOf(['owner'], roles), row('invoice', 'rwx'))).toBe(true);
  });
});
