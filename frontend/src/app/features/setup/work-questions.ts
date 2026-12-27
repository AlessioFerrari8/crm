import { Component, computed, inject, input, model } from '@angular/core';

import { I18nService } from '../../services/i18n';
import { Choice, ChoiceList } from './choice-list';
import { Invoicing } from './setup.models';

// "Come lavorate?": le fatture e il magazzino. Quello che sta dentro il tag compare sotto la risposta sulle fatture
@Component({
  selector: 'app-work-questions',
  imports: [ChoiceList],
  template: `
    <app-choice-list name="invoicing" [legend]="i18n.t('setup.invoicing')" [inline]="true" [choices]="invoicingChoices()"
                     [value]="invoicing()" (valueChange)="invoicing.set($any($event))" />
    <div role="status">
      @if (withoutInvoices() && invoicing() !== 'no') {
        <p class="mt-2 rounded-sm border border-base-300 bg-base-200/60 px-3 py-2 text-sm">{{ i18n.t('setup.withoutInvoices') }}</p>
      }
    </div>
    <ng-content />
    <app-choice-list class="mt-4" name="stock" [legend]="i18n.t('setup.stock')" [inline]="true" [choices]="stockChoices()"
                     [value]="stock() === null ? null : stock() ? 'yes' : 'no'" (valueChange)="stock.set($event === 'yes')" />
  `,
  host: { class: 'block' }
})
export class WorkQuestions {
  protected readonly i18n = inject(I18nService);

  readonly invoicing = model<Invoicing | null>(null);
  readonly stock = model<boolean | null>(null);
  readonly withoutInvoices = input(false);

  protected readonly stockChoices = computed<Choice[]>(() => [
    { value: 'yes', label: this.i18n.t('common.yes') },
    { value: 'no', label: this.i18n.t('common.no') }
  ]);
  protected readonly invoicingChoices = computed<Choice[]>(() => [...this.stockChoices(), { value: 'later', label: this.i18n.t('setup.later') }]);
}
