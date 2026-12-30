import { Component, input } from '@angular/core';

import { RecordContext } from '../../core/record-context';
import { Composer } from './composer';
import { TimelineStream } from './stream';

// La cronologia sulla scheda di un record: in cima quello che si può scrivere, sotto quello che è successo
@Component({
  selector: 'app-timeline-block',
  imports: [Composer, TimelineStream],
  template: `
    <app-composer [ctx]="ctx()" />
    <app-timeline-stream class="mt-4" [ctx]="ctx()" />
  `,
  host: { class: 'block' }
})
export class TimelineBlock {
  readonly ctx = input.required<RecordContext>();
}
