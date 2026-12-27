import { provideHttpClient } from '@angular/common/http';
import { TestBed } from '@angular/core/testing';
import { describe, expect, it } from 'vitest';

import { FieldDef, FieldType } from '../../models/object-type';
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
    type(fixture, 'price', '1.789');
    type(fixture, 'name', '1.789');
    expect(fixture.componentInstance.value()).toEqual({ price: 1.789, qty: '', name: '1.789' });
  });
});
