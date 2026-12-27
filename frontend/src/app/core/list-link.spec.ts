import { FilterGroup } from '../models/filter';
import { decodeFilter, encodeFilter, listLink } from './list-link';

describe('list link', () => {
  const filter: FilterGroup = {
    combinator: 'or',
    conditions: [
      { field: 'city', op: 'eq', value: 'Città di Castello' },
      { combinator: 'and', conditions: [{ field: 'amount', op: 'between', value: 1, value2: 10 }] }
    ]
  };

  it('keeps a filter with accents through the address', () => {
    const link = listLink('company', filter);
    expect(link).toMatch(/^\/o\/company\?f=[A-Za-z0-9_-]+$/);
    expect(decodeFilter(link.split('?f=')[1])).toEqual(filter);
  });

  it('leaves the address clean with an empty filter', () => {
    expect(listLink('company', { combinator: 'and', conditions: [] })).toBe('/o/company');
    expect(encodeFilter({ combinator: 'and', conditions: [] })).toBeNull();
  });

  it('refuses a broken value', () => {
    for (const bad of ['', '%%%', btoa('not json'), btoa('{"combinator":"xor","conditions":[]}'),
      btoa('{"combinator":"and","conditions":[{"field":"a","op":"drop"}]}'), btoa('null')]) {
      expect(decodeFilter(bad)).toBeNull();
    }
  });
});
