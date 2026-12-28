import { Route } from '@angular/router';

import { routes } from './app.routes';
import { it as italian } from './i18n/it';

const flatten = (list: Route[]): Route[] => list.flatMap((r) => [r, ...flatten(r.children ?? [])]);

describe('routes', () => {
  it('have titles that exist in the dictionary', () => {
    const titles = flatten(routes).map((r) => r.title).filter((t) => typeof t === 'string');
    expect(titles.filter((t) => !(t in italian))).toEqual([]);
  });

  it('load every page on demand', () => {
    expect(flatten(routes).filter((r) => r.component).map((r) => r.path)).toEqual([]);
  });

  // il router prende la prima che combacia: dopo o/:objectKey una pagina come o/invoice/new non si aprirebbe mai
  it('keep the generic record routes after all the others', () => {
    const guarded = routes.find((r) => r.path === '')!.children!.map((r) => r.path);
    expect(guarded.slice(-2)).toEqual(['o/:objectKey', 'o/:objectKey/:id']);
  });
});
