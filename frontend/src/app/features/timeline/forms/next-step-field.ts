import { Component, inject, model } from '@angular/core';

import { I18nService } from '../../../services/i18n';
import { nextMorning } from '../composer-dto';

// "E poi?": quello che resta da fare dopo. Scritto qui diventa un'attività
@Component({
  selector: 'app-next-step-field',
  template: `
    <label class="flex min-w-0 flex-1 basis-64 items-center gap-2 text-sm">
      <span class="shrink-0 font-medium">{{ i18n.t('timeline.then') }}</span>
      <input class="input input-sm w-full min-w-0 rounded-sm max-lg:h-11" maxlength="255" [placeholder]="i18n.t('timeline.then.example')" [value]="next()" (input)="next.set($any($event.target).value)" />
    </label>
    @if (next().trim()) {
      <input type="datetime-local" class="input input-sm w-auto rounded-sm max-lg:h-11" [attr.aria-label]="i18n.t('timeline.due')" [value]="at() || morning" (change)="at.set($any($event.target).value)" />
    }
  `,
  host: { class: 'flex flex-wrap items-center gap-2' }
})
export class NextStepField {
  protected readonly i18n = inject(I18nService);
  protected readonly morning = nextMorning(new Date());

  readonly next = model.required<string>();
  // vuoto: il mattino dopo
  readonly at = model.required<string>();
}
