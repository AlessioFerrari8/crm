import { Component, computed, inject, input, OnInit, signal, viewChild } from '@angular/core';
import { Router } from '@angular/router';
import { catchError, map, of, switchMap } from 'rxjs';

import { labelOf } from '../../core/label';
import { QUICK_FORMS } from '../../core/quick-create';
import { RecordRef } from '../../models/customer';
import { FieldDef, ObjectType, pointsToOff } from '../../models/object-type';
import { RecordItem } from '../../models/record';
import { I18nService, TranslationKey } from '../../services/i18n';
import { ObjectTypeService } from '../../services/object-type.service';
import { QuickCreateService, QuickRequest } from '../../services/quick-create.service';
import { RecordsService } from '../../services/records.service';
import { ToastService } from '../../services/toast.service';
import { CustomerPicker } from '../customer-picker/customer-picker';
import { DynamicForm } from '../dynamic-form/dynamic-form';
import { UiModal } from '../ui/modal';

type Kind = 'company' | 'private';

// quanti campi mostra il modulo breve di un tipo che non sta in QUICK_FORMS
const FALLBACK_FIELDS = 6;

// Un modulo breve: i campi che contano, "Tutti i campi" per il resto
@Component({
  selector: 'app-quick-form',
  imports: [UiModal, DynamicForm, CustomerPicker],
  templateUrl: './quick-form.html'
})
export class QuickForm implements OnInit {
  protected readonly i18n = inject(I18nService);
  private readonly quick = inject(QuickCreateService);
  private readonly records = inject(RecordsService);
  private readonly objectTypes = inject(ObjectTypeService);
  private readonly toasts = inject(ToastService);
  private readonly router = inject(Router);

  readonly request = input.required<QuickRequest>();
  private readonly form = viewChild(DynamicForm);

  protected readonly kinds: { id: Kind; labelKey: TranslationKey }[] = [
    { id: 'company', labelKey: 'customers.company' },
    { id: 'private', labelKey: 'customers.private' }
  ];
  protected readonly kind = signal<Kind | null>(null);
  protected readonly asksKind = computed(() => this.request().form === 'customer' && this.kinds.every((k) => this.quick.canOpen(k.id)));

  private readonly formId = computed(() => {
    if (this.request().form !== 'customer') return this.request().form;
    if (this.asksKind()) return this.kind();
    return this.quick.canOpen('company') ? 'company' : 'private';
  });
  protected readonly spec = computed(() => QUICK_FORMS[this.formId() ?? ''] ?? null);
  protected readonly type = computed<ObjectType | null>(() => {
    const id = this.formId();
    return id ? this.quick.type(this.spec()?.type ?? id) : null;
  });
  protected readonly title = computed(() => {
    const spec = this.spec();
    if (spec) return this.i18n.t(spec.titleKey);
    return this.request().form === 'customer' ? this.i18n.t('quick.newCustomer') : this.i18n.t('quick.new', { label: labelOf(this.type()) });
  });

  protected readonly full = signal(false);
  protected readonly version = signal(0);
  protected readonly initial = signal<Record<string, unknown>>({});
  protected readonly customer = signal<RecordRef | null>(null);
  protected readonly note = signal('');
  protected readonly saving = signal(false);

  protected readonly allFields = computed(() => (this.type()?.fields ?? []).filter((f) => !f.hidden && !f.readonly && !pointsToOff(f, this.objectTypes.objects())));
  protected readonly fields = computed<FieldDef[]>(() => {
    const all = this.allFields();
    if (this.full()) return all;
    const spec = this.spec();
    const chosen = spec
      ? spec.fields.map((key) => all.find((f) => f.key === key)).filter((f) => f !== undefined)
      : all.filter((f) => f.required || f.showInList).sort((a, b) => Number(b.required) - Number(a.required) || a.sortOrder - b.sortOrder).slice(0, FALLBACK_FIELDS);
    // un campo obbligatorio aggiunto dall'utente ci vuole comunque, se il modulo non ne sa già il valore
    const preset = spec?.preset ?? {};
    const list = [...chosen, ...all.filter((f) => f.required && !chosen.includes(f) && !(f.key in preset))];
    return list.map((f, i) => ({ ...f, section: null, sortOrder: i }));
  });

  ngOnInit(): void {
    this.customer.set(this.quick.customer());
    this.restart({ ...this.given(), ...this.titleData() });
  }

  protected choose(kind: Kind): void {
    const typed = this.form()?.value() ?? {};
    this.kind.set(kind);
    this.restart({ ...typed, ...this.titleData() });
  }

  protected showAll(): void {
    const typed = this.form()?.value() ?? {};
    this.full.set(true);
    this.restart({ ...this.spec()?.preset, ...this.given(), ...this.customerData(), ...typed });
  }

  protected close(): void {
    this.quick.close(this.request());
  }

  protected use(existing: RecordRef): void {
    this.finish(existing);
  }

  protected create(values: Record<string, unknown>, another: boolean): void {
    const type = this.type();
    if (!type || this.saving()) return;
    this.saving.set(true);
    const status = type.fields.find((f) => f.type === 'STATUS');
    const start = status ? { [status.key]: status.defaultValue ?? status.options?.[0]?.value } : {};
    const data = Object.fromEntries(
      Object.entries({ ...start, ...(this.full() ? {} : { ...this.today(), ...this.spec()?.preset, ...this.given(), ...this.customerData() }), ...values }).filter(([, v]) => v !== '' && v != null)
    );
    this.records
      .create(type.key, { data })
      .pipe(switchMap((created) => this.addNote(created)))
      .subscribe({
        next: (created) => {
          this.saving.set(false);
          this.toasts.success(this.i18n.t('quick.saved', { title: created.title || labelOf(type) }));
          // un tipo che era vuoto ora ha un record: il menu lo rimette al suo posto
          if (type.hasRecords === false) this.objectTypes.load().subscribe({ error: () => undefined });
          if (another) {
            this.note.set('');
            this.restart({});
          } else {
            this.finish({ id: created.id, objectKey: type.key, title: created.title });
          }
        },
        // il messaggio l'ha già dato errorToastInterceptor
        error: () => this.saving.set(false)
      });
  }

  private addNote(created: RecordItem) {
    const body = this.spec()?.note ? this.note().trim() : '';
    if (!body) return of(created);
    // il record ormai c'è: se la nota non riesce ci si va lo stesso
    return this.records.addNote(created.id, body).pipe(map(() => created), catchError(() => of(created)));
  }

  private finish(record: RecordRef): void {
    this.close();
    const done = this.request().done;
    if (done) done({ id: record.id, objectKey: record.objectKey, title: record.title });
    else this.router.navigate(['/o', record.objectKey, record.id]);
  }

  private customerData(): Record<string, unknown> {
    const c = this.customer();
    if (!c || !this.spec()?.customer) return {};
    return { [c.objectKey]: c.id };
  }

  // dove il cliente si sceglie nella finestra decide la scelta
  private given(): Record<string, unknown> {
    const { company, contact, ...others } = this.request().data ?? {};
    return this.spec()?.customer ? others : { ...this.request().data };
  }

  // il testo cercato da chi ha aperto la finestra, e l'azienda della scheda aperta per un suo contatto
  private titleData(): Record<string, unknown> {
    const text = this.request().text?.trim() ?? '';
    const type = this.type();
    if (!type) return {};
    const source = this.quick.customer();
    const data: Record<string, unknown> = this.formId() === 'contact' && source?.objectKey === 'company' ? { company: source.id } : {};
    if (!text) return data;
    if (type.key === 'contact') {
      const [first, ...rest] = text.split(/\s+/);
      return { ...data, firstName: first, lastName: rest.join(' ') };
    }
    const field = this.fields().find((f) => f.required && f.type === 'TEXT') ?? this.fields()[0];
    return field ? { ...data, [field.key]: text } : data;
  }

  private today(): Record<string, unknown> {
    const key = this.spec()?.today;
    const now = new Date();
    const two = (n: number) => String(n).padStart(2, '0');
    return key && this.allFields().some((f) => f.key === key) ? { [key]: `${now.getFullYear()}-${two(now.getMonth() + 1)}-${two(now.getDate())}` } : {};
  }

  private restart(data: Record<string, unknown>): void {
    this.initial.set({ ...this.today(), ...data });
    this.version.update((v) => v + 1);
  }
}
