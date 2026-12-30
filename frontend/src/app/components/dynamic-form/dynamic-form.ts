import { afterNextRender, Component, computed, DestroyRef, ElementRef, inject, input, OnInit, output, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { FormBuilder, FormGroup, ReactiveFormsModule, ValidatorFn, Validators } from '@angular/forms';

import { FieldDef, FieldType, pointsToOff } from '../../models/object-type';
import { SimilarCustomer } from '../../models/customer';
import { CustomerService } from '../../services/customer.service';
import { PermissionService } from '../../core/permissions';
import { FileInput } from '../file-input/file-input';
import { RelationInput } from '../relation-input/relation-input';
import { UiButton } from '../ui/button';
import { DecimalInput } from '../ui/decimal';
import { UiLabel } from '../ui/label';
import { UiUserPicker } from '../ui/user-picker';
import { fromLocalInput, toLocalInput } from '../../core/date-time';
import { labelOf } from '../../core/label';
import { I18nService } from '../../services/i18n';
import { ObjectTypeService } from '../../services/object-type.service';

// come renderizzare un campo in base al suo FieldType (semplifica i 39 tipi nei pochi widget
// realmente diversi)
type RenderKind = 'text' | 'number' | 'textarea' | 'boolean' | 'select' | 'multiselect' | 'date' | 'datetime' | 'time' | 'color' | 'relation' | 'user' | 'file';

function renderKind(type: FieldType): RenderKind {
  switch (type) {
    case 'LONGTEXT':
    case 'RICHTEXT':
    case 'ADDRESS':
    case 'JSON':
      return 'textarea';
    case 'NUMBER':
    case 'INTEGER':
    case 'BIGINT':
    case 'DECIMAL':
    case 'FLOAT':
    case 'PERCENT':
    case 'CURRENCY':
    case 'RATING':
    case 'DURATION':
      return 'number';
    case 'BOOLEAN':
      return 'boolean';
    case 'SELECT':
    case 'STATUS':
      return 'select';
    case 'MULTISELECT':
    case 'TAGS':
      return 'multiselect';
    case 'DATE':
      return 'date';
    case 'DATETIME':
    case 'TIMESTAMP':
      return 'datetime';
    case 'TIME':
      return 'time';
    case 'COLOR':
      return 'color';
    case 'RELATION':
    case 'LOOKUP':
      return 'relation';
    case 'USER':
      return 'user';
    case 'FILE':
    case 'IMAGE':
      return 'file';
    default:
      return 'text';
  }
}

interface RenderField {
  def: FieldDef;
  kind: RenderKind;
  inputType: string;
}

interface Section {
  name: string;
  fields: RenderField[];
}

@Component({
  selector: 'app-dynamic-form',
  standalone: true,
  imports: [DecimalInput, ReactiveFormsModule, RelationInput, FileInput, UiButton, UiLabel, UiUserPicker],
  templateUrl: './dynamic-form.html'
})
export class DynamicForm implements OnInit {
  protected readonly i18n = inject(I18nService);
  protected readonly labelOf = labelOf;
  private readonly fb = inject(FormBuilder);
  private readonly types = inject(ObjectTypeService).objects;
  private readonly permissions = inject(PermissionService);

  readonly fields = input.required<FieldDef[]>();
  readonly initialData = input<Record<string, unknown>>({});
  readonly submitting = input(false);
  // personalizzazioni per il riuso nel form pubblico (/f/{key}): etichetta submit e niente Annulla
  readonly submitLabel = input<string | null>(null);
  readonly showCancel = input(true);

  // un campo solo, modificato al suo posto: niente etichette, pulsanti piccoli
  readonly compact = input(false);
  // finestra piccola: campi su due colonne, pulsanti fermi in fondo
  readonly twoColumns = input(false);
  // secondo modo di salvare, accanto al primo (emette saveSecond)
  readonly secondLabel = input<string | null>(null);
  // tipo del record: su aziende, contatti e lead avvisa se c'è già qualcuno con gli stessi dati
  readonly objectKey = input<string | null>(null);
  // record in modifica; null: se ne sta creando uno
  readonly recordId = input<string | null>(null);

  readonly save = output<Record<string, unknown>>();
  readonly saveSecond = output<Record<string, unknown>>();
  readonly useExisting = output<SimilarCustomer>();
  readonly cancel = output<void>();

  // FormGroup costruito UNA volta in ngOnInit (gli input sono disponibili e stabili a quel
  // punto: questo componente viene ricreato a ogni apertura del drawer create/edit). Non lo
  // costruiamo in un computed() perche' un FormGroup e' stato mutabile, non valore derivato.
  protected form!: FormGroup;

  // gli istanti come sono arrivati, accanto a come si vedono: chi non li tocca non li cambia nemmeno di un secondo
  private readonly instants = new Map<string, { iso: unknown; local: string }>();

  private readonly customers = inject(CustomerService);
  private readonly destroyRef = inject(DestroyRef);
  protected readonly similar = signal<{ key: string; items: SimilarCustomer[] } | null>(null);
  private asked = '';

  constructor() {
    const host = inject<ElementRef<HTMLElement>>(ElementRef).nativeElement;
    afterNextRender(() => {
      if (this.compact() || this.twoColumns()) host.querySelector<HTMLElement>('input, select, textarea')?.focus({ preventScroll: true });
    });
  }

  ngOnInit(): void {
    this.form = this.buildForm();
  }

  // i valori scritti finora, come andrebbero salvati
  value(): Record<string, unknown> {
    const raw = this.form.getRawValue() as Record<string, unknown>;
    for (const [key, { iso, local }] of this.instants) raw[key] = raw[key] === local ? iso : fromLocalInput(raw[key]);
    for (const def of this.fields()) {
      // di un collegamento a un tipo spento non si dice niente: resta quello salvato
      if (pointsToOff(def, this.types())) delete raw[def.key];
      // un campo che il record non aveva, e che nessuno ha toccato, resta com'era
      if (this.recordId() !== null && this.initialData()[def.key] == null && !def.required && this.form.get(def.key)?.pristine) {
        delete raw[def.key];
      }
    }
    return raw;
  }

  protected setValue(def: FieldDef, value: unknown): void {
    const control = this.form.get(def.key);
    control?.setValue(value);
    control?.markAsDirty();
  }

  protected onEscape(event: Event): void {
    if (!this.compact() || event.defaultPrevented) return;
    event.preventDefault();
    this.cancel.emit();
  }

  // lasciando un campo che riconosce una persona o un'azienda. Avvisa e basta: salvare si può sempre
  protected lookForSimilar(def: FieldDef): void {
    const what = SIMILAR_FIELDS[def.key];
    if (!what || !['company', 'contact', 'lead'].includes(this.objectKey() ?? '') || !this.form.get(def.key)?.dirty) return;
    const text = (key: string) => String(this.form.get(key)?.value ?? '').trim();
    const value = def.key === 'firstName' || def.key === 'lastName' ? `${text('firstName')} ${text('lastName')}`.trim() : text(def.key);
    if (`${what}:${value}` === this.asked) return;
    this.asked = `${what}:${value}`;
    if (this.similar()?.key === def.key) this.similar.set(null);
    if (value.length < 3) return;
    this.customers
      .similar({ [what]: value }, this.recordId())
      .pipe(takeUntilDestroyed(this.destroyRef))
      .subscribe((items) => {
        if (items.length > 0) this.similar.set({ key: def.key, items });
      });
  }

  private buildForm(): FormGroup {
    const group: Record<string, unknown> = {};
    const data = this.initialData();
    for (const def of this.fields()) {
      if (def.type === 'AUTONUMBER' || def.type === 'FORMULA' || def.type === 'ROLLUP' || pointsToOff(def, this.types())) continue;
      const creating = this.recordId() === null;
      // il predefinito vale solo per un record nuovo
      let initial = data[def.key] ?? (creating ? def.defaultValue : null) ?? defaultFor(def, creating);
      if (renderKind(def.type) === 'datetime') {
        const local = toLocalInput(initial);
        this.instants.set(def.key, { iso: initial, local });
        initial = local;
      }
      group[def.key] = [{ value: initial, disabled: def.readonly }, buildValidators(def)];
    }
    return this.fb.group(group);
  }

  // i campi visibili e non readonly, in ordine, raggruppati per `section` (preservando l'ordine
  // di prima apparizione della sezione - stesso comportamento del DynamicForm React originale)
  protected readonly sections = computed<Section[]>(() => {
    const visible = this.fields()
      .filter((f) => !f.hidden && !pointsToOff(f, this.types()) && f.type !== 'AUTONUMBER' && f.type !== 'FORMULA' && f.type !== 'ROLLUP')
      .sort((a, b) => a.sortOrder - b.sortOrder);

    const order: string[] = [];
    const bySection = new Map<string, RenderField[]>();
    for (const def of visible) {
      const name = def.section ?? 'Generale';
      if (!bySection.has(name)) {
        bySection.set(name, []);
        order.push(name);
      }
      const kind = renderKind(def.type);
      bySection.get(name)!.push({ def, kind, inputType: inputTypeFor(def.type, kind) });
    }
    return order.map((name) => ({ name, fields: bySection.get(name)! }));
  });

  // obbligatorio e da scegliere in un elenco che il ruolo non può leggere: senza dirlo non si capisce perché non salva
  protected blocked(def: FieldDef): boolean {
    const target = def.config?.['targetObject'];
    return def.required && typeof target === 'string' && !this.permissions.can(target, 'read') && !this.form.get(def.key)?.value?.length;
  }

  protected optionsOf(def: FieldDef) {
    return def.options ?? [];
  }

  protected submit(second = false): void {
    if (this.form.invalid || this.submitting()) {
      this.form.markAllAsTouched();
      return;
    }
    (second ? this.saveSecond : this.save).emit(this.value());
  }
}

function inputTypeFor(type: FieldType, kind: RenderKind): string {
  if (kind === 'date') return 'date';
  if (kind === 'datetime') return 'datetime-local';
  if (kind === 'time') return 'time';
  if (kind === 'color') return 'color';
  switch (type) {
    case 'EMAIL':
      return 'email';
    case 'URL':
      return 'url';
    case 'PHONE':
      return 'tel';
    default:
      return 'text';
  }
}

// che cosa dice di un cliente ognuno di questi campi
const SIMILAR_FIELDS: Record<string, 'email' | 'phone' | 'vat' | 'name'> = {
  email: 'email', phone: 'phone', mobile: 'phone', vat: 'vat', name: 'name', firstName: 'name', lastName: 'name'
};

function defaultFor(def: FieldDef, creating: boolean): unknown {
  // un record nuovo comincia dal primo stato
  if (def.type === 'STATUS' && creating) return def.options?.[0]?.value ?? '';
  const kind = renderKind(def.type);
  if (kind === 'boolean') return false;
  if (kind === 'multiselect') return [];
  return '';
}

function buildValidators(def: FieldDef): ValidatorFn[] {
  const validators: ValidatorFn[] = [];
  if (def.required) validators.push(Validators.required);
  if (def.type === 'EMAIL') validators.push(Validators.email);
  // su un testo minimo e massimo sono lunghezze
  const kind = renderKind(def.type);
  if (kind === 'number') {
    if (def.min != null) validators.push(Validators.min(def.min));
    if (def.max != null) validators.push(Validators.max(def.max));
  } else if (kind === 'text' || kind === 'textarea') {
    if (def.min != null) validators.push(Validators.minLength(def.min));
    if (def.max != null) validators.push(Validators.maxLength(def.max));
  }
  if (def.pattern) validators.push(Validators.pattern(def.pattern));
  return validators;
}
