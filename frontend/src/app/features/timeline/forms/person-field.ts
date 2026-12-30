import { Component, inject, input, model } from '@angular/core';

import { I18nService } from '../../../services/i18n';
import { Person } from './people';

@Component({
  selector: 'app-person-field',
  template: `
    @if (people().length > 0) {
      <label class="flex min-w-0 items-center gap-2 text-sm">
        {{ i18n.t('timeline.with') }}
        <select class="select select-sm w-auto max-w-56 min-w-0 rounded-sm max-lg:h-11" (change)="value.set($any($event.target).value)">
          <option value="" [selected]="!value()">—</option>
          @for (p of people(); track p.id) {
            <option [value]="p.id" [selected]="p.id === value()">{{ p.title }}</option>
          }
        </select>
      </label>
    }
  `,
  host: { class: 'min-w-0' }
})
export class PersonField {
  protected readonly i18n = inject(I18nService);

  readonly people = input.required<Person[]>();
  // id della persona, vuoto per nessuna
  readonly value = model.required<string>();
}
