import { Component, computed, effect, inject, input, model } from '@angular/core';

import {
  FILTER_OPS,
  FilterCondition,
  FilterField,
  FilterGroup,
  FilterKind,
  FilterOp,
  NATIVE_FILTER_FIELDS,
  NO_VALUE_OPS,
  defaultOpForKind,
  filterKindOf,
  opShape,
  opsForKind
} from '../../models/filter';
import { FieldDef } from '../../models/object-type';
import { labelOf } from '../../core/label';
import { I18nService } from '../../services/i18n';
import { UserDirectory } from '../../services/user-directory.service';
import { RelationInput } from '../relation-input/relation-input';

// Costruttore di filtri AND/OR annidati. Ricorsivo: un sotto-gruppo è un altro <app-filter-builder>
// (il componente è importato in sé stesso, pattern standard per gli alberi standalone in AOT).
// Emette un FilterGroup nella forma che il backend (RecordFilterCompiler) si aspetta: condizione
// { field, op, value, value2 }, gruppo { combinator, conditions }. Gli operatori proposti dipendono
// dal tipo del campo scelto, così ogni confronto inviato al server è valido.
@Component({
  selector: 'app-filter-builder',
  standalone: true,
  imports: [FilterBuilder, RelationInput],
  templateUrl: './filter-builder.html'
})
export class FilterBuilder {
  protected readonly i18n = inject(I18nService);
  protected readonly labelOf = labelOf;
  private readonly directory = inject(UserDirectory);
  readonly fields = input<FieldDef[]>([]);
  readonly value = model.required<FilterGroup>();

  protected readonly ops = FILTER_OPS;
  protected readonly noValueOps = NO_VALUE_OPS;
  protected readonly opShape = opShape;
  protected readonly people = computed(() => this.directory.users() ?? []);

  constructor() {
    effect(() => {
      if (this.columns().some((c) => c.user) && this.directory.users() === null) this.directory.load();
    });
  }

  // colonne selezionabili: native (title/status/ownerId/createdAt/updatedAt) + i FieldDef filtrabili.
  // Lo status del record e il campo "status" sono lo stesso dato: si mostra una volta sola, con le sue scelte.
  // I campi nascosti (token, IP, versione precedente...) non si offrono.
  protected readonly columns = computed<FilterField[]>(() => {
    const fields = this.fields().filter((f) => f.filterable !== false && !f.hidden);
    const statusDef = fields.find((f) => f.key === 'status');
    const native: FilterField[] = NATIVE_FILTER_FIELDS.map((f) => {
      if (f.key === 'status' && statusDef?.options?.length) {
        return { key: f.key, label: this.i18n.t(f.labelKey), kind: 'select', options: statusDef.options };
      }
      return { key: f.key, label: this.i18n.t(f.labelKey), kind: f.kind, me: f.me, user: f.key === 'ownerId' };
    });
    const dynamic: FilterField[] = fields
      .filter((f) => f.key !== 'status')
      .map((f) => {
        const choices = (f.type === 'SELECT' || f.type === 'STATUS') && f.options?.length ? f.options : undefined;
        return {
          key: f.key,
          label: labelOf(f),
          kind: choices ? ('select' as const) : filterKindOf(f.type),
          me: f.type === 'USER',
          user: f.type === 'USER',
          options: choices,
          field: f.type === 'RELATION' ? f : undefined,
          input: f.type === 'TIME' ? ('time' as const) : undefined
        };
      });
    return [...native, ...dynamic];
  });

  protected fieldInfo(key: string): FilterField {
    return this.columns().find((c) => c.key === key) ?? { key, label: key, kind: 'text' };
  }

  protected opsFor(c: FilterCondition): typeof FILTER_OPS {
    const allowed = opsForKind(this.fieldInfo(c.field).kind);
    return this.ops.filter((o) => allowed.includes(o.value));
  }

  protected isGroup(c: FilterCondition | FilterGroup): c is FilterGroup {
    return (c as FilterGroup).combinator !== undefined;
  }

  protected asCondition(c: FilterCondition | FilterGroup): FilterCondition {
    return c as FilterCondition;
  }

  protected asGroup(c: FilterCondition | FilterGroup): FilterGroup {
    return c as FilterGroup;
  }

  protected setCombinator(combinator: string): void {
    this.value.update((v) => ({ ...v, combinator: combinator === 'or' ? 'or' : 'and' }));
  }

  protected addCondition(): void {
    const field = this.columns()[0]?.key ?? 'title';
    const op = defaultOpForKind(this.fieldInfo(field).kind);
    this.value.update((v) => ({ ...v, conditions: [...v.conditions, { field, op }] }));
  }

  protected addGroup(): void {
    this.value.update((v) => ({ ...v, conditions: [...v.conditions, { combinator: 'and', conditions: [] }] }));
  }

  protected removeAt(i: number): void {
    this.value.update((v) => ({ ...v, conditions: v.conditions.filter((_, j) => j !== i) }));
  }

  protected patchCondition(i: number, patch: Partial<FilterCondition>): void {
    this.value.update((v) => {
      const next = [...v.conditions];
      next[i] = { ...(next[i] as FilterCondition), ...patch };
      return { ...v, conditions: next };
    });
  }

  protected patchGroup(i: number, group: FilterGroup): void {
    this.value.update((v) => {
      const next = [...v.conditions];
      next[i] = group;
      return { ...v, conditions: next };
    });
  }

  protected changeField(i: number, field: string): void {
    const old = this.asCondition(this.value().conditions[i]);
    const oldKind = this.fieldInfo(old.field).kind;
    const newKind = this.fieldInfo(field).kind;
    const allowed = opsForKind(newKind);
    const op = oldKind === newKind && allowed.includes(old.op) ? old.op : defaultOpForKind(newKind);
    const patch: Partial<FilterCondition> = { field, op };
    if (oldKind !== newKind || !allowed.includes(old.op)) {
      patch.value = undefined;
      patch.value2 = undefined;
    }
    this.patchCondition(i, patch);
  }

  protected changeOp(i: number, op: FilterOp): void {
    const old = this.asCondition(this.value().conditions[i]).op;
    const patch: Partial<FilterCondition> = { op };
    if (NO_VALUE_OPS.includes(op)) {
      patch.value = undefined;
      patch.value2 = undefined;
    } else if (opShape(old) !== opShape(op)) {
      // una lista vuota, non un valore mancante: il server la legge come elenco e non va in errore
      patch.value = opShape(op) === 'list' ? [] : undefined;
      patch.value2 = undefined;
    }
    this.patchCondition(i, patch);
  }

  protected setValue(i: number, which: 'value' | 'value2', raw: string): void {
    const c = this.asCondition(this.value().conditions[i]);
    const parsed = this.parse(this.fieldInfo(c.field).kind, c.op, raw);
    this.patchCondition(i, which === 'value' ? { value: parsed } : { value2: parsed });
  }

  private parse(kind: FilterKind, op: FilterOp, raw: string): unknown {
    if (opShape(op) === 'list') {
      return raw.split(',').map((s) => s.trim()).filter((s) => s.length > 0).map((s) => this.scalar(kind, s));
    }
    return this.scalar(kind, raw);
  }

  private scalar(kind: FilterKind, raw: string): unknown {
    const text = raw.trim();
    if (kind === 'number') {
      if (text === '') return null;
      const n = Number(text);
      return Number.isFinite(n) ? n : null;
    }
    if (kind === 'date') return text === '' ? null : raw;
    if (kind === 'boolean') return text === 'true' ? true : text === 'false' ? false : null;
    return raw;
  }

  protected scalarText(value: unknown): string {
    return value == null ? '' : String(value);
  }

  protected isPicked(value: unknown, option: string): boolean {
    return this.selectedValues(value).includes(option);
  }

  protected setPick(i: number, value: string): void {
    this.patchCondition(i, { value: value === '' ? undefined : value });
  }

  protected setListPick(i: number, event: Event): void {
    const selected = [...(event.target as HTMLSelectElement).selectedOptions].map((o) => o.value);
    this.patchCondition(i, { value: selected });
  }

  protected selectedValues(value: unknown): string[] {
    if (value == null || value === '') return [];
    return Array.isArray(value) ? value.map(String) : [String(value)];
  }

  // una persona già scelta che non è più nell'elenco (chi non lavora più qui) resta visibile
  protected strayUser(value: unknown): string | null {
    const stray = this.strayUsers(value);
    return stray.length ? stray[0] : null;
  }

  protected strayUsers(value: unknown): string[] {
    const known = new Set(this.people().map((p) => p.id));
    return this.selectedValues(value).filter((v) => v !== '$me' && !known.has(v));
  }

  // una scelta tolta dal tipo di scheda: la condizione vale ancora, quindi si deve vedere
  protected strayOption(info: FilterField, value: unknown): string | null {
    const text = this.scalarText(value);
    return text && !info.options?.some((o) => o.value === text) ? text : null;
  }

  protected relationValue(value: unknown): string | string[] | null {
    if (value == null || value === '') return null;
    return Array.isArray(value) ? value.map(String) : String(value);
  }

  protected relationField(field: FieldDef, op: FilterOp): FieldDef {
    return { ...field, config: { ...(field.config ?? {}), multiple: opShape(op) === 'list' } };
  }

  protected setRelation(i: number, value: string | string[] | null): void {
    const empty = value == null || value === '' || (Array.isArray(value) && value.length === 0);
    this.patchCondition(i, { value: empty ? undefined : value });
  }

  protected inputType(c: FilterCondition): string {
    if (opShape(c.op) === 'list') return 'text';
    const info = this.fieldInfo(c.field);
    if (info.input) return info.input;
    return info.kind === 'number' ? 'number' : info.kind === 'date' ? 'date' : 'text';
  }

  protected booleanValue(value: unknown): string {
    return value === true ? 'true' : value === false ? 'false' : '';
  }

  protected displayValue(value: unknown): string {
    if (value == null) return '';
    if (Array.isArray(value)) {
      return value.map((v) => (v === '$me' ? this.i18n.t('filter.me') : String(v))).join(', ');
    }
    if (value === '$me') return this.i18n.t('filter.me');
    return String(value);
  }
}
