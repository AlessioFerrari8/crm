import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';

import { RecordContext } from '../../../core/record-context';
import { AuthService } from '../../../services/auth.service';
import { LinksBlock } from './links-block';

describe('links of a record', () => {
  it('lists the ones made by hand and those of a hidden field: the others are read where they are', async () => {
    TestBed.configureTestingModule({
      providers: [RecordContext, provideRouter([]), provideHttpClient(), provideHttpClientTesting(), { provide: AuthService, useValue: { user: signal({}) } }]
    });
    const http = TestBed.inject(HttpTestingController);
    const ctx = TestBed.inject(RecordContext);
    ctx.open('contact', 'r1');
    const record = (id: string, title: string, key: string) => ({ id, title, objectType: { key, label: key } });
    const me = record('r1', 'Mario', 'contact');
    http.expectOne((r) => r.url.endsWith('/records/contact/r1')).flush({
      record: { id: 'r1', title: 'Mario', data: {} },
      outgoing: [
        { id: '1', relationKey: 'contact.company', source: me, target: record('a', 'Rossi srl', 'company') },
        { id: '2', relationKey: 'related', source: me, target: record('b', 'Bianchi srl', 'company') }
      ],
      incoming: [
        { id: '3', relationKey: 'quote.contact', source: record('q', 'PREV-1', 'quote'), target: me },
        { id: '4', relationKey: 'quote.nota', source: record('c', 'Verdi srl', 'company'), target: me },
        { id: '5', relationKey: 'task.about', source: record('t', 'Richiamare', 'task'), target: me }
      ]
    });
    const f = TestBed.createComponent(LinksBlock);
    f.componentRef.setInput('ctx', ctx);
    f.autoDetectChanges();
    http.expectOne((r) => r.url.endsWith('/api/objects')).flush([{ key: 'task', fields: [{ key: 'about', type: 'RELATION', hidden: true }] }]);
    await f.whenStable();
    const rows = [...(f.nativeElement as HTMLElement).querySelectorAll('li')];
    expect(rows.map((li) => li.querySelector('a')?.textContent)).toEqual(['Bianchi srl', 'Verdi srl', 'Richiamare']);
    // quello di un campo non si toglie da qui
    expect(rows.map((li) => !!li.querySelector('button'))).toEqual([true, true, false]);
  });
});
