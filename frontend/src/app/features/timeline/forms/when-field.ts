import { Component, inject, model, signal } from '@angular/core';

import { toLocalInput } from '../../../core/date-time';
import { I18nService } from '../../../services/i18n';

// Quando è successo: adesso, finché non lo si cambia
@Component({
  selector: 'app-when-field',
  template: `
    @if (value() || changing()) {
      <label class="flex items-center gap-2 text-sm">
        {{ i18n.t('timeline.when') }}
        <input type="datetime-local" class="input input-sm w-auto rounded-sm max-lg:h-11" [max]="now" [value]="value() || now" (change)="value.set($any($event.target).value)" />
      </label>
    } @else {
      <p class="text-sm">
        {{ i18n.t('timeline.now') }} <button type="button" class="link link-hover text-base-content/70 max-lg:min-h-11" (click)="changing.set(true)">{{ i18n.t('timeline.changeWhen') }}</button>
      </p>
    }
  `
})
export class WhenField {
  protected readonly i18n = inject(I18nService);
  protected readonly now = toLocalInput(new Date().toISOString());
  protected readonly changing = signal(false);

  // come lo vuole un campo datetime-local; vuoto: adesso
  readonly value = model.required<string>();
}
