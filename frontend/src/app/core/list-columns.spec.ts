import { Injector } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { firstValueFrom, of, throwError } from 'rxjs';

import { ListColumn, loadColumns } from './list-columns';

describe('computed columns', () => {
  const column = (key: string, load: ListColumn['load']): ListColumn => ({ type: 'company', key, labelKey: 'common.tag', load });

  it('asks every column once for the page and keeps the ones that answer', async () => {
    const asked: string[][] = [];
    const columns = [
      column('due', (ids) => (asked.push(ids), of({ a: { text: '10' } }))),
      column('broken', () => throwError(() => new Error('no')))
    ];
    const values = await firstValueFrom(loadColumns(columns, ['a', 'b'], TestBed.inject(Injector)));
    expect(asked).toEqual([['a', 'b']]);
    expect(values).toEqual({ due: { a: { text: '10' } }, broken: {} });
  });
});
