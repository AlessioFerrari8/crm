import { Component, computed, DestroyRef, inject, input } from '@angular/core';

import { RecordContext } from '../../../core/record-context';
import { EInvoiceService } from '../../../services/e-invoice.service';

// che cosa manca per generare la fattura elettronica, una voce per riga
@Component({
  selector: 'app-e-invoice-block',
  template: `
    @if (missing(); as message) {
      <div class="alert alert-error rounded-sm py-2 text-sm whitespace-pre-line mb-4">{{ message }}</div>
    }
  `,
  host: { class: 'block' }
})
export class EInvoiceBlock {
  private readonly eInvoices = inject(EInvoiceService);
  readonly ctx = input.required<RecordContext>();

  protected readonly missing = computed(() => {
    const missing = this.eInvoices.missing();
    return missing?.invoiceId === this.ctx().recordId() ? missing.message : null;
  });

  constructor() {
    inject(DestroyRef).onDestroy(() => this.eInvoices.missing.set(null));
  }
}
