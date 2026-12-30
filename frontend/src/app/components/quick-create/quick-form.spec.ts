import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { signal } from '@angular/core';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter, Router } from '@angular/router';

import { IMeResponse } from '../../models/IMeResponse';
import { AuthService } from '../../services/auth.service';
import { I18nService } from '../../services/i18n';
import { ObjectTypeService } from '../../services/object-type.service';
import { QuickCreateService } from '../../services/quick-create.service';
import { QuickCreate } from './quick-create';

const field = (key: string, type = 'TEXT', more = {}) => ({ id: key, key, label: key, type, required: false, sortOrder: 0, options: null, config: null, ...more });
const objects = [
  { id: 'company', key: 'company', label: 'Azienda', enabled: true, fields: [field('name', 'TEXT', { required: true }), field('vat'), field('phone', 'PHONE'), field('email', 'EMAIL'), field('city'), field('iban')] },
  { id: 'contact', key: 'contact', label: 'Contatto', enabled: true, fields: [field('firstName', 'TEXT', { required: true }), field('lastName'), field('phone', 'PHONE'), field('email', 'EMAIL'), field('city'), field('type', 'SELECT', { required: true })] },
  { id: 'invoice', key: 'invoice', label: 'Fattura', enabled: true, fields: [field('number'), field('issueDate', 'DATE'), field('dueDate', 'DATE')] },
  { id: 'task', key: 'task', label: 'Attività', enabled: true, fields: [field('title', 'TEXT', { required: true }), field('dueDate', 'DATETIME'), field('status', 'STATUS', { options: [{ value: 'todo', label: 'Da fare' }] }), field('company', 'RELATION')] }
];

describe('quick form', () => {
  const user = signal<Partial<IMeResponse> | null>({});
  let http: HttpTestingController;
  let f: ComponentFixture<QuickCreate>;
  let quick: QuickCreateService;
  const el = () => f.nativeElement as HTMLElement;
  const settle = async () => {
    f.detectChanges();
    await f.whenStable();
    f.detectChanges();
  };
  const button = (text: string) => [...el().querySelectorAll('button')].find((b) => b.textContent!.trim() === text)!;
  const write = (name: string, value: string) => {
    const input = el().querySelector<HTMLInputElement>(`input[aria-label="${name}"]`)!;
    input.value = value;
    input.dispatchEvent(new Event('input', { bubbles: true }));
    return input;
  };

  beforeEach(async () => {
    user.set({});
    TestBed.configureTestingModule({
      imports: [QuickCreate],
      providers: [provideRouter([{ path: '**', children: [] }]), provideHttpClient(), provideHttpClientTesting(), { provide: AuthService, useValue: { user } }]
    });
    TestBed.inject(I18nService).use('it');
    http = TestBed.inject(HttpTestingController);
    TestBed.inject(ObjectTypeService).load().subscribe();
    http.expectOne((r) => r.url.endsWith('/api/objects')).flush(objects);
    quick = TestBed.inject(QuickCreateService);
    f = TestBed.createComponent(QuickCreate);
    await settle();
  });

  it('asks company or private person, and creates a contact without a company for the second', async () => {
    quick.openForm('customer');
    await settle();
    expect(el().querySelector('app-dynamic-form')).toBeNull();
    expect(el().querySelector('fieldset [role=group]')!.classList).toContain('gap-2');
    button('Privato').click();
    await settle();
    // il tipo lo decide la scelta qui sopra: non si chiede due volte, nemmeno se è obbligatorio
    expect(el().querySelector('app-dynamic-form select')).toBeNull();
    write('firstName', 'Anna');
    const note = el().querySelector<HTMLTextAreaElement>('#quick-note')!;
    note.value = 'chiamare di sera';
    note.dispatchEvent(new Event('input'));
    button('Salva').click();
    const post = http.expectOne((r) => r.url.endsWith('/api/records/contact'));
    expect(post.request.body).toEqual({ data: { type: 'private', firstName: 'Anna' } });
    post.flush({ id: 'c1', title: 'Anna', data: {} });
    const saved = http.expectOne((r) => r.url.endsWith('/api/records/c1/notes'));
    expect(saved.request.body.body).toBe('chiamare di sera');
    saved.flush({});
    await settle();
    expect(TestBed.inject(Router).url).toBe('/o/contact/c1');
    expect(quick.requests()).toEqual([]);
  });

  it('creates a company, keeping what both forms have when the choice changes', async () => {
    quick.openForm('customer');
    await settle();
    button('Privato').click();
    await settle();
    write('phone', '0461 1');
    button('Azienda').click();
    await settle();
    write('name', 'Rossi srl');
    button('Salva').click();
    expect(http.expectOne((r) => r.url.endsWith('/api/records/company')).request.body.data).toEqual({ name: 'Rossi srl', phone: '0461 1' });
  });

  it('does not ask when only one can be created', async () => {
    user.set({ permissions: { contact: { read: true, write: true, execute: false, scope: 'ALL' } } });
    quick.openForm('customer');
    await settle();
    expect(el().querySelector('fieldset [role=group]')).toBeNull();
    expect(el().querySelector('input[aria-label="firstName"]')).not.toBeNull();
  });

  it('fills in the customer of the open record, and starts from the first status', async () => {
    quick.customer.set({ id: 'a1', objectKey: 'company', title: 'Rossi srl' });
    quick.openForm('task');
    await settle();
    expect(el().textContent).toContain('Rossi srl');
    write('title', 'Sopralluogo');
    button('Salva').click();
    expect(http.expectOne((r) => r.url.endsWith('/api/records/task')).request.body.data).toEqual({ title: 'Sopralluogo', status: 'todo', company: 'a1' });
  });

  it('starts from what the opener already knows, but the customer is the one chosen in the window', async () => {
    quick.customer.set({ id: 'p1', objectKey: 'contact', title: 'Mario' });
    quick.open({ form: 'task', data: { company: 'a1', project: 'pr1' } });
    await settle();
    write('title', 'Sopralluogo');
    button('Salva').click();
    expect(http.expectOne((r) => r.url.endsWith('/api/records/task')).request.body.data).toEqual({ title: 'Sopralluogo', status: 'todo', project: 'pr1', contact: 'p1' });
  });

  it('says who is already there on leaving the field, not while typing', async () => {
    quick.openForm('company');
    await settle();
    const input = write('vat', '01234567890');
    await settle();
    http.expectNone((r) => r.url.includes('/similar'));
    input.dispatchEvent(new FocusEvent('focusout', { bubbles: true }));
    const asked = http.expectOne((r) => r.url.endsWith('/api/customers/similar'));
    expect(asked.request.params.get('vat')).toBe('01234567890');
    asked.flush([{ id: 'x', objectKey: 'company', title: 'Rossi srl', city: 'Trento', reason: 'vat' }]);
    await settle();
    expect(el().textContent).toContain("C'è già: Rossi srl, Trento");
    button('Usa questo').click();
    await settle();
    expect(TestBed.inject(Router).url).toBe('/o/company/x');
  });

  it('dates a new invoice today', async () => {
    const now = new Date();
    quick.openForm('invoice');
    await settle();
    button('Salva').click();
    const sent = http.expectOne((r) => r.url.endsWith('/api/records/invoice')).request.body.data.issueDate as string;
    expect(sent.split('-').map(Number)).toEqual([now.getFullYear(), now.getMonth() + 1, now.getDate()]);
  });
});
