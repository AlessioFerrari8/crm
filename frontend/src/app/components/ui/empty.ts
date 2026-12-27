import { Component, input, output } from '@angular/core';

import { UiButton } from './button';

// Quando non c'è niente da mostrare: che cosa manca, perché serve, e il pulsante per cominciare
@Component({
  selector: 'ui-empty',
  imports: [UiButton],
  template: `
    <h2 class="font-semibold">{{ title() }}</h2>
    @if (sentence(); as s) {
      <p class="mt-1 text-sm text-base-content/70 max-w-prose">{{ s }}</p>
    }
    @if (action(); as label) {
      <ui-button class="mt-4" (click)="act.emit()">{{ label }}</ui-button>
    }
  `,
  host: { class: 'flex flex-col items-center py-12 px-4 text-center' }
})
export class UiEmpty {
  readonly title = input.required<string>();
  readonly sentence = input<string | null>(null);
  // testo del pulsante; null: nessun pulsante
  readonly action = input<string | null>(null);
  readonly act = output<void>();
}
