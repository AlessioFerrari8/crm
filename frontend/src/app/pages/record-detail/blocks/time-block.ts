import { Component, inject, input } from '@angular/core';

import { RecordTime } from '../../../components/record-time/record-time';
import { RecordContext } from '../../../core/record-context';
import { ActivitiesService } from '../../../features/timeline/activities.service';

@Component({
  selector: 'app-time-block',
  imports: [RecordTime],
  template: `<app-record-time [recordId]="ctx().recordId()" [readonly]="!ctx().canWrite()" (changed)="activities.touch()" />`,
  host: { class: 'block' }
})
export class TimeBlock {
  protected readonly activities = inject(ActivitiesService);
  readonly ctx = input.required<RecordContext>();
}
