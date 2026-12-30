import { Component, computed, effect, inject, input } from '@angular/core';
import { RouterLink } from '@angular/router';
import { Copy, LucideAngularModule } from 'lucide-angular';

import { FieldCell, fieldCell, relationTitle } from '../../core/field-format';
import { RecordContext } from '../../core/record-context';
import { FieldDef } from '../../models/object-type';
import { I18nService } from '../../services/i18n';
import { ToastService } from '../../services/toast.service';
import { UserDirectory } from '../../services/user-directory.service';
import { UiPhoneLink } from './phone-link';

interface RelationCell {
  kind: 'relations';
  text: string;
  links: { title: string; route: string[] | null }[];
}

// Il valore di un campo da leggere: nome della persona, titolo e link del record collegato, etichette colorate, importo,
// telefono ed email da toccare. Il pulsante che compare accanto lo copia
@Component({
  selector: 'ui-field-value',
  imports: [RouterLink, LucideAngularModule, UiPhoneLink],
  templateUrl: './field-value.html',
  host: { class: 'group/value' }
})
export class UiFieldValue {
  protected readonly i18n = inject(I18nService);
  private readonly directory = inject(UserDirectory);
  private readonly toasts = inject(ToastService);
  // c'è solo dentro la pagina di un record: fuori (elenchi) il numero resta senza ritorno da registrare
  private readonly recordCtx = inject(RecordContext, { optional: true });

  readonly field = input.required<FieldDef>();
  readonly value = input<unknown>(null);

  protected readonly CopyIcon = Copy;
  // manca se la pagina non è servita in https
  private readonly clipboard = navigator.clipboard as Clipboard | undefined;

  // i telefoni passano a ui-phone-link: numero da toccare più il menu Chiama, WhatsApp, Copia
  protected readonly phone = computed(() => {
    const value = this.value();
    return this.field().type === 'PHONE' && value != null && value !== '' ? String(value) : null;
  });
  protected readonly recordId = computed(() => this.recordCtx?.recordId() || null);
  protected readonly recordName = computed(() => this.recordCtx?.record()?.title ?? null);

  protected readonly cell = computed<FieldCell | RelationCell>(() => {
    const field = this.field();
    const value = this.value();
    if (value == null || value === '') return { kind: 'text', text: '—' };
    if (field.type === 'RELATION') {
      const target = field.config?.['targetObject'];
      const links = [value].flat().map((id) => ({
        title: relationTitle(String(id)),
        route: typeof target === 'string' && target ? ['/o', target, String(id)] : null
      }));
      return { kind: 'relations', text: links.map((l) => l.title).join(', '), links };
    }
    // nei record più vecchi c'è un nome scritto a mano: resta quello
    if (field.type === 'USER') return { kind: 'text', text: this.directory.nameOf(String(value)) ?? String(value) };
    return fieldCell(field, value);
  });

  protected readonly copyText = computed(() => {
    if (this.phone()) return null;
    const c = this.cell();
    const text = c.kind === 'chips' ? (c.chips ?? []).map((chip) => chip.label).join(', ') : c.text;
    return this.clipboard && text && text !== '—' ? text : null;
  });

  constructor() {
    effect(() => {
      if (this.field().type === 'USER' && this.value()) this.directory.load();
    });
  }

  protected copy(text: string): void {
    this.clipboard?.writeText(text).then(() => this.toasts.success(this.i18n.t('common.copied')), () => undefined);
  }
}
