import { Component, input } from '@angular/core';

import { RecordTime } from '../../../components/record-time/record-time';
import { RecordContext } from '../../../core/record-context';

@Component({
  selector: 'app-time-block',
  imports: [RecordTime],
  template: `<app-record-time [recordId]="ctx().recordId()" [readonly]="!ctx().canWrite()" />`,
  host: { class: 'block' }
})
export class TimeBlock {
  readonly ctx = input.required<RecordContext>();
}
