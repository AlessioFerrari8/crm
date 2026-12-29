import { signal } from '@angular/core';
import { provideHttpClient } from '@angular/common/http';
import { TestBed } from '@angular/core/testing';
import { describe, expect, it } from 'vitest';

import { FieldDef, FieldType, ObjectType } from '../../models/object-type';
import { AuthService } from '../../services/auth.service';
import { I18nService } from '../../services/i18n';
import { ObjectTypeService } from '../../services/object-type.service';
import { DynamicForm } from './dynamic-form';

function field(key: string, type: FieldType, extra: Partial<FieldDef> = {}): FieldDef {
  return { id: key, key, type, label: key, sortOrder: 0, required: false, hidden: false, readonly: false, ...extra } as FieldDef;
}

function form(fields: FieldDef[], data: Record<string, unknown> = {}, recordId: string | null = null) {
  TestBed.configureTestingModule({ providers: [provideHttpClient()] });
  const fixture = TestBed.createComponent(DynamicForm);
  fixture.componentRef.setInput('fields', fields);
  fixture.componentRef.setInput('initialData', data);
  fixture.componentRef.setInput('recordId', recordId);
  fixture.detectChanges();
  return fixture;
}

function type(fixture: ReturnType<typeof form>, key: string, text: string) {
  const input = fixture.nativeElement.querySelector(`input[aria-label="${key}"]`) as HTMLInputElement;
  input.value = text;
  input.dispatchEvent(new Event('input'));
}

describe('dynamic form numbers', () => {
  it('sends what a number box holds as a number', () => {
    const fixture = form([field('price', 'DECIMAL'), field('qty', 'INTEGER'), field('name', 'TEXT')]);
    type(fixture, 'price', '1,789');
    type(fixture, 'name', '1.789');
    expect(fixture.componentInstance.value()).toEqual({ price: 1.789, qty: '', name: '1.789' });
  });
});

describe('dynamic form defaults', () => {
  const stage = field('status', 'STATUS', { options: [{ value: 'open', label: 'Open' }] });
  const fields = [stage, field('source', 'TEXT', { defaultValue: 'web' }), field('vip', 'BOOLEAN'), field('tags', 'TAGS'), field('name', 'TEXT')];

  it('fills the defaults on a new record', () => {
    expect(form(fields).componentInstance.value()).toEqual({ status: 'open', source: 'web', vip: false, tags: [], name: '' });
  });

  it('leaves the empty fields of an old record alone', () => {
    const fixture = form(fields, { name: 'Rossi', status: null }, 'r1');
    expect(fixture.componentInstance.value()).toEqual({ name: 'Rossi' });
    type(fixture, 'source', 'fiera');
    expect(fixture.componentInstance.value()).toEqual({ name: 'Rossi', source: 'fiera' });
  });
});

describe('dynamic form links', () => {
  it('neither show nor send a link to a type that is off', () => {
    const types = signal([{ key: 'company' } as ObjectType]);
    TestBed.configureTestingModule({ providers: [{ provide: ObjectTypeService, useValue: { objects: types } }] });
    const link = (key: string) => field(key, 'RELATION', { required: true, config: { targetObject: key } });
    const fixture = form([field('name', 'TEXT'), link('project')], { name: 'Rossi', project: 'p1' }, 'r1');
    expect(fixture.nativeElement.textContent).not.toContain('project');
    expect(fixture.componentInstance.value()).toEqual({ name: 'Rossi' });
  });
});

describe('dynamic form links a role cannot read', () => {
  it('say which field is missing and whom to ask', () => {
    TestBed.configureTestingModule({
      providers: [{ provide: AuthService, useValue: { user: () => ({ permissions: { contact: { read: true } } }) } }]
    });
    const link = (key: string) => field(key, 'RELATION', { label: key.toUpperCase(), required: true, config: { targetObject: key } });
    const fixture = form([link('company'), link('contact')]);
    TestBed.inject(I18nService).use('it');
    fixture.detectChanges();
    const text = fixture.nativeElement.textContent as string;
    expect(text).toContain('«COMPANY» è obbligatorio');
    expect(text).not.toContain('«CONTACT»');
  });
});
