import { Component, inject, model } from '@angular/core';

import { I18nService } from '../../../services/i18n';

@Component({
  selector: 'app-minutes-field',
  template: `
    <label class="flex items-center gap-2 text-sm">
      <input type="number" min="0" max="1440" inputmode="numeric" class="input input-sm w-18 rounded-sm tabular-nums max-lg:h-11" [value]="value()" (input)="value.set($any($event.target).value)" />
      {{ i18n.t('timeline.minutesField') }}
    </label>
  `
})
export class MinutesField {
  protected readonly i18n = inject(I18nService);
  readonly value = model.required<string>();
}
