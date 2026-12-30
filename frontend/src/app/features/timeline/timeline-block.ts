import { Component, computed, inject, input } from '@angular/core';

import { RecordContext } from '../../core/record-context';
import { CUSTOMER_KEYS } from '../../models/customer';
import { I18nService } from '../../services/i18n';
import { Composer } from './composer';
import { TimelineStream } from './stream';

// La cronologia sulla scheda di un record: in cima quello che si può scrivere, sotto quello che è successo
@Component({
  selector: 'app-timeline-block',
  imports: [Composer, TimelineStream],
  template: `
    <div class="flex gap-2">
      <app-composer class="min-w-0 flex-1" [ctx]="ctx()" />
      @if (first()) {
        <button type="button" class="btn btn-ghost min-h-11 rounded-sm lg:hidden" (click)="toFields()">{{ i18n.t('detail.fields') }}</button>
      }
    </div>
    <app-timeline-stream class="mt-4" [ctx]="ctx()" />
  `,
  host: { class: 'block', '[class.mt-6]': '!first()' }
})
export class TimelineBlock {
  protected readonly i18n = inject(I18nService);
  readonly ctx = input.required<RecordContext>();
  // sui clienti apre la pagina, e i campi vengono dopo. Sugli altri tipi segue i campi
  protected readonly first = computed(() => CUSTOMER_KEYS.includes(this.ctx().objectKey()));

  // sul telefono i dati del cliente, col suo numero, stanno sotto una cronologia che può essere lunga
  protected toFields(): void {
    const fields = document.getElementById('record-fields');
    fields?.scrollIntoView();
    fields?.focus({ preventScroll: true });
  }
}
