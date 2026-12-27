import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';

import { IMeResponse } from '../../models/IMeResponse';
import { AuthService } from '../../services/auth.service';
import { QuickCreate } from './quick-create';

const KEYS = ['lead', 'company', 'ticket', 'calendar_event', 'contact', 'opportunity', 'project', 'task'];

describe('quick create', () => {
  const user = signal<Partial<IMeResponse> | null>({});

  function render(off: string[] = []): HTMLElement {
    TestBed.configureTestingModule({
      imports: [QuickCreate],
      providers: [provideRouter([]), provideHttpClient(), provideHttpClientTesting(), { provide: AuthService, useValue: { user } }]
    });
    const fixture = TestBed.createComponent(QuickCreate);
    TestBed.inject(HttpTestingController)
      .expectOne((r) => r.url.endsWith('/api/objects'))
      .flush([...KEYS].reverse().map((key) => ({ id: key, key, label: `nome ${key}`, enabled: !off.includes(key), fields: [{ id: 'f', key: 'name', label: 'Nome', type: 'TEXT', required: true, sortOrder: 0 }] })));
    fixture.autoDetectChanges();
    fixture.nativeElement.querySelector('button').click();
    fixture.detectChanges();
    return fixture.nativeElement;
  }
  const entries = (el: HTMLElement) => [...el.querySelectorAll('.grid button')].map((b) => b.textContent!.trim());

  beforeEach(() => user.set({}));

  it('offers the eight common types, by their own name and in order', () => {
    expect(entries(render())).toEqual(KEYS.map((k) => `nome ${k}`));
  });

  it('leaves out what is off or cannot be created', () => {
    user.set({ permissions: { lead: { read: true, write: true, execute: false, scope: 'ALL' }, task: { read: true, write: true, execute: false, scope: 'ALL' }, contact: { read: true, write: false, execute: false, scope: 'ALL' } } });
    expect(entries(render(['lead']))).toEqual(['nome task']);
  });

  it('opens the required fields of the type', async () => {
    const el = render();
    (el.querySelector('.grid button') as HTMLElement).click();
    await new Promise((r) => setTimeout(r));
    expect(el.querySelector('app-dynamic-form')).not.toBeNull();
  });
});
