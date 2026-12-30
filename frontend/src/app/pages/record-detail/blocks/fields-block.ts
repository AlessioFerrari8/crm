import { Component, computed, DestroyRef, inject, input, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';

import { DynamicForm } from '../../../components/dynamic-form/dynamic-form';
import { UiFieldValue } from '../../../components/ui/field-value';
import { labelOf } from '../../../core/label';
import { RecordContext } from '../../../core/record-context';
import { CUSTOMER_KEYS } from '../../../models/customer';
import { FieldDef, FieldType, pointsToOff } from '../../../models/object-type';
import { I18nService } from '../../../services/i18n';
import { ObjectTypeService } from '../../../services/object-type.service';

const COMPUTED: FieldType[] = ['AUTONUMBER', 'FORMULA', 'ROLLUP'];
const LINKS: FieldType[] = ['EMAIL', 'PHONE', 'URL', 'RELATION', 'FILE', 'IMAGE'];
const WIDE: FieldType[] = ['LONGTEXT', 'RICHTEXT', 'JSON'];

// I dati del record, divisi per sezione. Un clic su un valore lo modifica al suo posto; i campi vuoti stanno ripiegati
@Component({
  selector: 'app-fields-block',
  imports: [DynamicForm, UiFieldValue],
  templateUrl: './fields-block.html',
  host: { id: 'record-fields', tabindex: '-1', class: 'block scroll-mt-20 outline-none @container', '[class.mt-6]': 'aside()' }
})
export class FieldsBlock {
  protected readonly i18n = inject(I18nService);
  protected readonly labelOf = labelOf;
  private readonly destroyRef = inject(DestroyRef);
  private readonly types = inject(ObjectTypeService).objects;
  readonly ctx = input.required<RecordContext>();
  protected readonly aside = computed(() => CUSTOMER_KEYS.includes(this.ctx().objectKey()));

  protected readonly editClass =
    'absolute top-1.5 right-0 text-xs underline cursor-pointer text-base-content/70 opacity-0 group-hover:opacity-100 focus-visible:opacity-100 max-lg:min-h-8';

  protected readonly showEmpty = signal(false);
  protected readonly editing = signal<string | null>(null);
  protected readonly saving = signal(false);

  // lo stato è nella testata
  private readonly fields = computed<FieldDef[]>(() =>
    (this.ctx().type()?.fields ?? []).filter((f) => !f.hidden && f.type !== 'STATUS' && !pointsToOff(f, this.types())).sort((a, b) => a.sortOrder - b.sortOrder)
  );
  protected readonly emptyCount = computed(() => this.fields().filter((f) => this.isEmpty(f)).length);

  protected readonly sections = computed(() => {
    const all = this.fields();
    // un record con niente di scritto non è una pagina bianca
    const shown = all.filter((f) => this.showEmpty() || !this.isEmpty(f) || f.key === this.editing());
    const names = [...new Set(shown.map((f) => f.section ?? ''))];
    // di lato sta fra altri riquadri, ognuno col suo titolo
    const only = this.aside() ? this.i18n.t('detail.fields') : '';
    return names.map((name) => ({ name: names.length > 1 ? name : only, fields: shown.filter((f) => (f.section ?? '') === name) }));
  });

  protected valueOf(field: FieldDef): unknown {
    return this.ctx().record()?.data[field.key];
  }

  protected wide(field: FieldDef): boolean {
    return WIDE.includes(field.type);
  }

  // toccarlo apre il link: per modificarlo ci vuole il pulsante
  protected isLink(field: FieldDef): boolean {
    return LINKS.includes(field.type);
  }

  protected canEdit(field: FieldDef): boolean {
    return this.ctx().editable() && !field.readonly && !COMPUTED.includes(field.type);
  }

  protected onValueClick(field: FieldDef, event: MouseEvent): void {
    // i link e il pulsante "copia" restano quello che sono, e chi seleziona del testo non vuole modificarlo
    if ((event.target as HTMLElement).closest('a, button') || !getSelection()?.isCollapsed) return;
    this.editing.set(field.key);
  }

  protected save(field: FieldDef, data: Record<string, unknown>): void {
    this.saving.set(true);
    this.ctx()
      .patch({ [field.key]: data[field.key] })
      .pipe(takeUntilDestroyed(this.destroyRef))
      .subscribe({
        next: () => {
          this.saving.set(false);
          this.stop(field);
        },
        // resta aperto con quello che si è scritto; il messaggio l'ha già dato errorToastInterceptor
        error: () => this.saving.set(false)
      });
  }

  // chi usa la tastiera torna dov'era
  protected stop(field: FieldDef): void {
    this.editing.set(null);
    setTimeout(() => document.getElementById(`edit-${field.key}`)?.focus({ preventScroll: true }));
  }

  private isEmpty(field: FieldDef): boolean {
    const value = this.valueOf(field);
    return value == null || value === '' || value === false || (Array.isArray(value) && value.length === 0);
  }
}
