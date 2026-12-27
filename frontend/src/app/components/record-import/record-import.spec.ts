import { describe, expect, it } from 'vitest';

import { FieldDef } from '../../models/object-type';
import { importTargets } from './record-import';

describe('import targets', () => {
  const field = (key: string, type = 'TEXT', readonly = false) => ({ key, type, readonly }) as FieldDef;
  const fields = [field('name'), field('number', 'AUTONUMBER'), field('sentAt', 'DATETIME', true), field('total', 'CURRENCY', true)];

  it('leaves out what the server would refuse', () => {
    expect(importTargets('deal', fields).map((f) => f.key)).toEqual(['name']);
  });

  it('keeps the totals of quotes and invoices', () => {
    expect(importTargets('quote', fields).map((f) => f.key)).toEqual(['name', 'total']);
    expect(importTargets('invoice', fields).map((f) => f.key)).toEqual(['name', 'total']);
  });
});
