import { Component, input, model } from '@angular/core';

export interface Choice {
  value: string;
  label: string;
  about?: string;
}

// Una domanda con una sola risposta. `inline` per le risposte brevi, una accanto all'altra
@Component({
  selector: 'app-choice-list',
  template: `
    <fieldset>
      <legend class="mb-1.5 text-sm font-medium" [class.sr-only]="hideLegend()">{{ legend() }}</legend>
      <div class="rounded-sm border border-base-300 {{ inline() ? 'flex divide-x' : 'divide-y' }} divide-base-300">
        @for (c of choices(); track c.value) {
          <label class="flex min-h-11 flex-auto cursor-pointer items-center gap-2.5 px-3 py-2 text-sm hover:bg-base-200/50">
            <input type="radio" class="radio radio-primary radio-sm shrink-0" [name]="name()" [value]="c.value" [checked]="value() === c.value" (change)="value.set(c.value)" />
            <span class="min-w-0">
              <span class="block">{{ c.label }}</span>
              @if (c.about) {
                <span class="block text-base-content/70">{{ c.about }}</span>
              }
            </span>
          </label>
        }
      </div>
    </fieldset>
  `,
  host: { class: 'block' }
})
export class ChoiceList {
  readonly name = input.required<string>();
  readonly legend = input.required<string>();
  readonly choices = input.required<Choice[]>();
  readonly hideLegend = input(false);
  readonly inline = input(false);
  readonly value = model<string | null>(null);
}
