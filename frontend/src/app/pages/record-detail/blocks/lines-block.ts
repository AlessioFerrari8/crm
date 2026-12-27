import { Component, input } from '@angular/core';

import { DocumentLines } from '../../../components/document-lines/document-lines';
import { RecordContext } from '../../../core/record-context';

// le righe scrivono i totali dentro Record.data lato server: dopo un salvataggio il record va riletto
@Component({
  selector: 'app-lines-block',
  imports: [DocumentLines],
  template: `
    <app-document-lines class="block mt-6"
      [documentId]="ctx().recordId()"
      [documentDiscount]="numberOf('discountTotal')"
      [shippingCost]="numberOf('shippingCost')"
      [readonlyMode]="!ctx().editable()"
      (saved)="ctx().reload()" />
  `,
  host: { class: 'block' }
})
export class LinesBlock {
  readonly ctx = input.required<RecordContext>();

  protected numberOf(key: string): number {
    return Number(this.ctx().record()?.data[key] ?? 0) || 0;
  }
}
