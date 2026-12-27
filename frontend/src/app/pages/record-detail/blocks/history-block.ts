import { Component, input } from '@angular/core';

import { RecordHistory } from '../../../components/record-history/record-history';
import { RecordContext } from '../../../core/record-context';

@Component({
  selector: 'app-history-block',
  imports: [RecordHistory],
  template: `<app-record-history [objectKey]="ctx().objectKey()" [recordId]="ctx().recordId()" [version]="ctx().record()?.updatedAt" />`,
  host: { class: 'block' }
})
export class HistoryBlock {
  readonly ctx = input.required<RecordContext>();
}
