import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { vi } from 'vitest';

import { FilterBuilder } from './filter-builder';
import {
  FilterGroup,
  FilterKind,
  completeFilter,
  defaultOpForKind,
  filterKindOf,
  opsForKind
} from '../../models/filter';
import { FIELD_TYPES, FieldDef, FieldType } from '../../models/object-type';
import { PersonOption } from '../../models/person-option';
import { I18nService } from '../../services/i18n';

const fieldTypes = (): FieldType[] => FIELD_TYPES;

const field = (key: string, type: FieldType, extra: Partial<FieldDef> = {}): FieldDef => ({
  id: key,
  key,
  label: key,
  type,
  description: null,
  placeholder: null,
  required: false,
  showInList: true,
  defaultValue: null,
  min: null,
  max: null,
  step: null,
  pattern: null,
  section: null,
  width: '',
  sortOrder: 0,
  options: null,
  config: null,
  filterable: true,
  hidden: false,
  indexed: false,
  readonly: false,
  sortable: true,
  unique: false,
  icon: null,
  ...extra
});

describe('filter builder', () => {
  beforeEach(() => {
    TestBed.configureTestingModule({
      imports: [FilterBuilder],
      providers: [provideHttpClient(), provideHttpClientTesting()]
    });
    TestBed.inject(I18nService).use('it');
  });

  const render = (fields: FieldDef[], value: FilterGroup, people: PersonOption[] = []): ComponentFixture<FilterBuilder> => {
    const fixture = TestBed.createComponent(FilterBuilder);
    fixture.componentRef.setInput('fields', fields);
    fixture.componentRef.setInput('value', value);
    fixture.detectChanges();
    const http = TestBed.inject(HttpTestingController);
    http.match((r) => r.url.endsWith('/api/users/options')).forEach((r) => r.flush(people));
    fixture.detectChanges();
    return fixture;
  };

  const change = (fixture: ComponentFixture<FilterBuilder>, el: HTMLSelectElement, value: string) => {
    el.value = value;
    el.dispatchEvent(new Event('change'));
    fixture.detectChanges();
  };

  it('offers people from the directory and "io" ($me) for the owner and user fields, single and in a list', () => {
    const fixture = render(
      [field('agent', 'USER')],
      {
        combinator: 'and',
        conditions: [
          { field: 'ownerId', op: 'eq' },
          { field: 'agent', op: 'in' }
        ]
      },
      [
        { id: 'u1', name: 'Anna Bianchi', active: true },
        { id: 'u2', name: 'Luca Neri', active: true }
      ]
    );
    const root = fixture.nativeElement as HTMLElement;
    const selects = [...root.querySelectorAll('select')] as HTMLSelectElement[];
    const owner = selects[3];
    const agent = selects[6];
    expect(owner.multiple).toBe(false);
    expect([...owner.options].map((o) => o.textContent?.trim())).toEqual(['', 'io', 'Anna Bianchi', 'Luca Neri']);
    expect([...owner.options].map((o) => o.value)).toEqual(['', '$me', 'u1', 'u2']);
    expect(agent.multiple).toBe(true);
    expect([...agent.options].map((o) => o.value)).toEqual(['$me', 'u1', 'u2']);

    owner.value = 'u1';
    owner.dispatchEvent(new Event('change'));
    fixture.detectChanges();
    expect((fixture.componentInstance.value().conditions[0] as { value?: unknown }).value).toBe('u1');

    owner.value = '$me';
    owner.dispatchEvent(new Event('change'));
    fixture.detectChanges();
    expect((fixture.componentInstance.value().conditions[0] as { value?: unknown }).value).toBe('$me');

    agent.options[0].selected = true;
    agent.dispatchEvent(new Event('change'));
    fixture.detectChanges();
    const agentCond = fixture.componentInstance.value().conditions[1] as { value?: unknown };
    expect(agentCond.value).toEqual(['$me']);
  });

  it('shows status once with its labels and leaves hidden fields out', () => {
    const fixture = render(
      [
        field('status', 'STATUS', {
          label: 'Stato',
          options: [
            { value: 'accepted', label: 'Accettato' },
            { value: 'sent', label: 'Inviato' }
          ]
        }),
        field('acceptToken', 'TEXT', { label: 'Token del link', hidden: true }),
        field('company', 'RELATION', { label: 'Azienda', config: { targetObject: 'company' } })
      ],
      { combinator: 'and', conditions: [{ field: 'status', op: 'eq' }] }
    );
    const root = fixture.nativeElement as HTMLElement;
    const selects = [...root.querySelectorAll('select')] as HTMLSelectElement[];
    const fields = [...selects[1].options].map((o) => o.textContent?.trim());
    expect(fields.filter((f) => f === 'Stato')).toHaveLength(1);
    expect(fields).not.toContain('Token del link');
    expect([...selects[2].options].map((o) => o.value)).toEqual(['eq', 'ne', 'in', 'nin', 'isEmpty', 'isNotEmpty']);

    const value = selects[3];
    expect(value.tagName).toBe('SELECT');
    expect([...value.options].map((o) => o.textContent?.trim())).toEqual(['', 'Accettato', 'Inviato']);
    expect([...value.options].map((o) => o.value)).toEqual(['', 'accepted', 'sent']);
    value.value = 'accepted';
    value.dispatchEvent(new Event('change'));
    fixture.detectChanges();
    expect((fixture.componentInstance.value().conditions[0] as { value?: unknown }).value).toBe('accepted');
  });

  it('proposes only comparisons valid for the field type and fixes the operator when the field changes', () => {
    const fixture = render(
      [
        field('name', 'TEXT'),
        field('due', 'DATE'),
        field('amount', 'NUMBER'),
        field('done', 'BOOLEAN'),
        field('agent', 'USER')
      ],
      { combinator: 'and', conditions: [{ field: 'name', op: 'contains', value: 'ros' }] }
    );
    const root = fixture.nativeElement as HTMLElement;
    const selects = () => [...root.querySelectorAll('select')] as HTMLSelectElement[];
    const condition = () => fixture.componentInstance.value().conditions[0] as {
      field: string;
      op: string;
      value?: unknown;
      value2?: unknown;
    };
    const options = (sel: HTMLSelectElement) => [...sel.options].map((o) => o.value);

    expect(condition()).toEqual({ field: 'name', op: 'contains', value: 'ros' });

    change(fixture, selects()[1], 'due');
    expect(condition().field).toBe('due');
    expect(condition().op).toBe('eq');
    expect(condition().value).toBeUndefined();
    expect(options(selects()[2])).not.toContain('contains');
    expect(options(selects()[2])).toContain('between');

    change(fixture, selects()[2], 'between');
    const dates = () => [...root.querySelectorAll('input')] as HTMLInputElement[];
    expect(dates().every((i) => i.type === 'date')).toBe(true);
    dates()[0].value = '2026-01-01';
    dates()[0].dispatchEvent(new Event('input'));
    fixture.detectChanges();
    dates()[1].value = '2026-12-31';
    dates()[1].dispatchEvent(new Event('input'));
    fixture.detectChanges();
    expect(condition().value).toBe('2026-01-01');
    expect(condition().value2).toBe('2026-12-31');

    change(fixture, selects()[1], 'amount');
    expect(condition().op).toBe('eq');
    const amount = root.querySelector('input') as HTMLInputElement;
    expect(amount.type).toBe('number');
    amount.value = '42.5';
    amount.dispatchEvent(new Event('input'));
    fixture.detectChanges();
    expect(condition().value).toBe(42.5);

    change(fixture, selects()[1], 'done');
    expect(condition().op).toBe('eq');
    expect(options(selects()[2])).toEqual(['eq', 'ne', 'isEmpty', 'isNotEmpty']);
    const bool = selects()[3];
    expect([...bool.options].map((o) => o.value)).toEqual(['', 'true', 'false']);
    change(fixture, bool, 'true');
    expect(condition().value).toBe(true);

    change(fixture, selects()[1], 'agent');
    expect(condition().op).toBe('eq');
    expect([...selects()[3].options].map((o) => o.value)).toContain('$me');
  });

  it('changes to in with an empty list so the server never receives a missing value', () => {
    const fixture = render([field('name', 'TEXT')], {
      combinator: 'and',
      conditions: [{ field: 'name', op: 'contains', value: 'ros' }]
    });
    const root = fixture.nativeElement as HTMLElement;
    const op = [...root.querySelectorAll('select')][2] as HTMLSelectElement;
    change(fixture, op, 'in');
    const cond = fixture.componentInstance.value().conditions[0] as { op: string; value?: unknown };
    expect(cond.op).toBe('in');
    expect(cond.value).toEqual([]);
  });

  it('lets a list of values be typed for in and nin even on numbers and dates', () => {
    const fixture = render([field('due', 'DATE')], {
      combinator: 'and',
      conditions: [{ field: 'due', op: 'in' }]
    });
    const root = fixture.nativeElement as HTMLElement;
    const input = root.querySelector('input') as HTMLInputElement;
    expect(input.type).toBe('text');
    input.value = '2026-01-01, 2026-02-01';
    input.dispatchEvent(new Event('input'));
    fixture.detectChanges();
    const cond = fixture.componentInstance.value().conditions[0] as { value?: unknown };
    expect(cond.value).toEqual(['2026-01-01', '2026-02-01']);
  });

  it('maps field types to the comparisons the backend can run', () => {
    expect(filterKindOf('TEXT')).toBe('text');
    expect(filterKindOf('NUMBER')).toBe('number');
    expect(filterKindOf('CURRENCY')).toBe('number');
    expect(filterKindOf('DATE')).toBe('date');
    expect(filterKindOf('DATETIME')).toBe('date');
    expect(filterKindOf('TIME')).toBe('date');
    expect(filterKindOf('BOOLEAN')).toBe('boolean');
    expect(filterKindOf('USER')).toBe('list');
    expect(filterKindOf('RELATION')).toBe('list');
    expect(filterKindOf('STATUS')).toBe('select');
    expect(filterKindOf('SELECT')).toBe('select');

    const kinds: FilterKind[] = ['text', 'number', 'date', 'boolean', 'list', 'select'];
    for (const kind of kinds) {
      expect(opsForKind(kind)).toContain(defaultOpForKind(kind));
    }
    expect(opsForKind('date')).not.toContain('contains');
    expect(opsForKind('number')).not.toContain('contains');
    expect(opsForKind('boolean')).toEqual(['eq', 'ne', 'isEmpty', 'isNotEmpty']);
    expect(opsForKind('list')).not.toContain('contains');

    // ogni tipo di campo propone almeno un confronto, e uno di partenza valido
    for (const type of fieldTypes()) {
      const kind = filterKindOf(type);
      expect(opsForKind(kind), type).toContain(defaultOpForKind(kind));
    }
  });

  it('leaves out the conditions still being written', () => {
    const done: FilterGroup['conditions'] = [
      { field: 'name', op: 'isEmpty' },
      { field: 'active', op: 'eq', value: false },
      { field: 'amount', op: 'between', value: 0, value2: 5 }
    ];
    const half: FilterGroup['conditions'] = [
      { field: 'title', op: 'contains' },
      { field: 'createdAt', op: 'eq', value: null },
      { field: 'amount', op: 'between', value: 1 },
      { field: 'status', op: 'in', value: [] },
      { combinator: 'or', conditions: [{ field: 'title', op: 'eq', value: '' }] }
    ];
    expect(completeFilter({ combinator: 'or', conditions: [...half, ...done] })).toEqual({ combinator: 'or', conditions: done });
  });

  it('uses a time input for time fields', () => {
    const fixture = render([field('when', 'TIME')], {
      combinator: 'and',
      conditions: [{ field: 'when', op: 'eq', value: '14:30' }]
    });
    const input = (fixture.nativeElement as HTMLElement).querySelector('input') as HTMLInputElement;
    expect(input.type).toBe('time');
  });

  it('searches linked records instead of typing their id', async () => {
    vi.useFakeTimers();
    try {
      const fixture = render(
        [field('company', 'RELATION', { label: 'Azienda', config: { targetObject: 'company' } })],
        { combinator: 'and', conditions: [{ field: 'company', op: 'eq' }] }
      );
      const root = fixture.nativeElement as HTMLElement;
      const picker = root.querySelector('app-relation-input');
      expect(picker).toBeTruthy();
      const search = picker!.querySelector('input') as HTMLInputElement;
      search.value = 'Rossi';
      search.dispatchEvent(new Event('input'));
      await vi.advanceTimersByTimeAsync(300);
      fixture.detectChanges();

      const http = TestBed.inject(HttpTestingController);
      const req = http.expectOne((r) => r.url.endsWith('/api/records/company') && r.params.get('q') === 'Rossi');
      req.flush({
        items: [{
          id: 'c1', title: 'Rossi Srl', status: null, ownerId: null, data: {},
          createdAt: '2026-01-01T00:00:00Z', updatedAt: '2026-01-01T00:00:00Z'
        }],
        total: 1, page: 1, pageSize: 8, object: null, relationTitles: {}
      });
      fixture.detectChanges();
      const result = [...picker!.querySelectorAll('button')].find((b) => b.textContent?.includes('Rossi Srl'))!;
      result.click();
      fixture.detectChanges();
      expect((fixture.componentInstance.value().conditions[0] as { value?: unknown }).value).toBe('c1');
    } finally {
      vi.useRealTimers();
    }
  });
});
