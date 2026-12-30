import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { Component, signal, Type } from '@angular/core';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';

import { mergeRelationTitles } from '../../core/field-format';
import { FieldDef } from '../../models/object-type';
import { it as italian } from '../../i18n/it';
import { I18nService } from '../../services/i18n';
import { UiEmpty } from './empty';
import { UiFieldValue } from './field-value';
import { UiMoneyInput } from './money-input';
import { PageAction, UiPageHeader } from './page-header';
import { UiUserPicker } from './user-picker';

describe('shared pieces', () => {
  let http: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({ providers: [provideRouter([]), provideHttpClient(), provideHttpClientTesting()] });
    http = TestBed.inject(HttpTestingController);
    TestBed.inject(I18nService).use('it');
  });

  async function render<T>(type: Type<T>, inputs: Record<string, unknown> = {}): Promise<ComponentFixture<T>> {
    const fixture = TestBed.createComponent(type);
    for (const [name, value] of Object.entries(inputs)) fixture.componentRef.setInput(name, value);
    fixture.autoDetectChanges();
    await fixture.whenStable();
    return fixture;
  }
  const text = (f: ComponentFixture<unknown>) => (f.nativeElement as HTMLElement).textContent!.replace(/\s+/g, ' ').trim();

  describe('ui-money-input', () => {
    const field = (f: ComponentFixture<unknown>) => f.nativeElement.querySelector('input') as HTMLInputElement;
    const write = async (f: ComponentFixture<unknown>, value: string, leave = true) => {
      field(f).value = value;
      field(f).dispatchEvent(new Event('input'));
      if (leave) field(f).dispatchEvent(new Event('blur'));
      await f.whenStable();
    };

    it('takes 1.234,56 and writes it back in order', async () => {
      const f = await render(UiMoneyInput);
      await write(f, '1234,5');
      expect(f.componentInstance.value()).toBe(1234.5);
      expect(field(f).value).toBe('1.234,50');
      await write(f, '1.234,56');
      expect(f.componentInstance.value()).toBe(1234.56);
    });

    it('leaves the text alone while writing', async () => {
      const f = await render(UiMoneyInput);
      await write(f, '12,', false);
      expect(field(f).value).toBe('12,');
      expect(f.componentInstance.value()).toBe(12);
    });

    it('says when it is not an amount, and keeps what was written', async () => {
      const f = await render(UiMoneyInput, { value: 5 });
      expect(field(f).value).toBe('5,00');
      await write(f, 'dodici');
      expect([f.componentInstance.value(), f.componentInstance.invalid(), field(f).value]).toEqual([null, true, 'dodici']);
      expect(text(f)).toContain('1.234,50');
      await write(f, '12');
      expect([f.componentInstance.value(), f.componentInstance.invalid()]).toEqual([12, false]);
    });
  });

  describe('ui-field-value', () => {
    const def = (type: string, config: Record<string, unknown> | null = null) => ({ id: 'f', key: 'f', label: 'F', type, config, options: [] }) as unknown as FieldDef;

    it('links the records it points to, by title', async () => {
      mergeRelationTitles({ c1: 'Acme S.p.A.', c2: 'Rossi & C.' });
      const f = await render(UiFieldValue, { field: def('RELATION', { targetObject: 'company' }), value: ['c1', 'c2'] });
      expect(text(f)).toBe('Acme S.p.A., Rossi & C.');
      expect([...f.nativeElement.querySelectorAll('a')].map((a: HTMLAnchorElement) => a.getAttribute('href'))).toEqual(['/o/company/c1', '/o/company/c2']);
    });

    it('shows the name of a person', async () => {
      const f = await render(UiFieldValue, { field: def('USER'), value: 'u2' });
      http.expectOne((r) => r.url.endsWith('/api/users/options')).flush([{ id: 'u2', name: 'Luca Neri', active: true }]);
      await f.whenStable();
      expect(text(f)).toBe('Luca Neri');
    });

    it('makes phone and email something to tap', async () => {
      const f = await render(UiFieldValue, { field: def('PHONE'), value: '+39 0461 123456' });
      expect(f.nativeElement.querySelector('a').getAttribute('href')).toBe('tel:+390461123456');
    });

    it('treats a phone as its own cell kind, with ui-phone-link and no plain copy button', async () => {
      const f = await render(UiFieldValue, { field: def('PHONE'), value: '+39 0461 123456' });
      expect((f.componentInstance as unknown as { cell(): { kind: string } }).cell().kind).toBe('phone');
      expect(f.nativeElement.querySelector('ui-phone-link a').getAttribute('href')).toBe('tel:+390461123456');
      expect(f.nativeElement.querySelector(':scope > button')).toBeNull();
    });

    it('shows a dash for nothing', async () => {
      expect(text(await render(UiFieldValue, { field: def('RELATION'), value: null }))).toBe('—');
    });
  });

  describe('ui-user-picker', () => {
    const options = (f: ComponentFixture<unknown>) => [...f.nativeElement.querySelectorAll('option')].map((o: HTMLOptionElement) => o.textContent!.trim() + (o.selected ? '*' : ''));
    const people = [{ id: 'u1', name: 'Anna', active: true }, { id: 'u2', name: 'Luca', active: false }, { id: 'u3', name: 'Ugo', active: false }];

    it('offers who works here, and who is already chosen', async () => {
      const f = await render(UiUserPicker, { label: 'Proprietario', value: 'u2' });
      http.expectOne((r) => r.url.endsWith('/api/users/options')).flush(people);
      await f.whenStable();
      expect(options(f)).toEqual(['—', 'Anna', 'Luca*']);
    });

    it('uses the full list of an older server', async () => {
      const f = await render(UiUserPicker, { label: 'Proprietario' });
      http.expectOne((r) => r.url.endsWith('/api/users/options')).flush({}, { status: 404, statusText: 'x' });
      http.expectOne((r) => r.url.endsWith('/api/users')).flush([{ id: 'u1', name: '', email: 'a@example.com', isActive: true }]);
      await f.whenStable();
      expect(options(f)).toEqual(['—*', 'a@example.com']);
    });

    it('shows nothing to who cannot read the people', async () => {
      const f = await render(UiUserPicker, { label: 'Proprietario' });
      for (const path of ['/api/users/options', '/api/users']) http.expectOne((r) => r.url.endsWith(path)).flush({}, { status: 403, statusText: 'x' });
      await f.whenStable();
      expect(text(f)).toBe('');
    });
  });

  it('ui-page-header shows one main action and puts the others in the menu', async () => {
    const done: string[] = [];
    const action = (label: string, primary = false): PageAction => ({ label, primary, run: () => done.push(label) });
    const f = await render(UiPageHeader, { title: 'Contatti', count: 1234, actions: [action('Esporta'), action('Nuovo', true), action('Importa')] });
    const buttons = () => [...f.nativeElement.querySelectorAll('button')].map((b: HTMLElement) => b.textContent!.trim());
    expect(text(f)).toContain('Contatti 1234'.replace('1234', (1234).toLocaleString('it-IT')));
    expect(buttons()).toEqual([italian['common.more'], 'Nuovo']);

    f.nativeElement.querySelector('button').click();
    await new Promise((r) => setTimeout(r));
    expect(buttons()).toEqual([italian['common.more'], 'Esporta', 'Importa', 'Nuovo']);
    expect(document.activeElement?.textContent?.trim() ?? '').toBe(f.nativeElement.isConnected ? 'Esporta' : '');
    f.nativeElement.querySelectorAll('[role=menuitem]')[1].click();
    await f.whenStable();
    expect(done).toEqual(['Importa']);
    expect(buttons()).toHaveLength(2);
  });

  it('ui-empty says what is missing and how to begin', async () => {
    @Component({ imports: [UiEmpty], template: `<ui-empty title="Nessun contatto" sentence="Aggiungi il primo." action="Nuovo contatto" (act)="n.set(n() + 1)" />` })
    class Host {
      readonly n = signal(0);
    }
    const f = await render(Host);
    expect(f.nativeElement.querySelector('h2').textContent).toBe('Nessun contatto');
    expect(f.nativeElement.querySelector('p').textContent).toBe('Aggiungi il primo.');
    expect(f.nativeElement.querySelector('button').textContent.trim()).toBe('Nuovo contatto');
    f.nativeElement.querySelector('button').click();
    expect(f.componentInstance.n()).toBe(1);
  });
});
