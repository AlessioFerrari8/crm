import { Component, computed, effect, inject, input, model, signal, untracked } from '@angular/core';

import { currencySymbol, formatAmount } from '../../core/field-format';
import { parseAmount } from '../../core/parse-amount';
import { I18nService } from '../../services/i18n';
import { UserPreferenceService } from '../../services/user-preference.service';

// Importo scritto come viene: "1.234,56", "1234.5", "€ 80". value è il numero, null se il campo è vuoto o il testo non è
// un importo (allora invalid è vero). Uscendo dal campo il testo si riscrive nel formato delle preferenze
@Component({
  selector: 'ui-money-input',
  template: `
    <label class="input rounded-sm w-full" [class.input-error]="invalid()">
      <input type="text" inputmode="decimal" autocomplete="off" class="text-right tabular-nums"
             [id]="inputId()" [attr.aria-label]="label()" [attr.aria-invalid]="invalid()" [disabled]="disabled()"
             [value]="text()" (input)="onInput($any($event.target).value)" (blur)="tidy()" />
      <span class="text-base-content/60" aria-hidden="true">{{ symbol() }}</span>
    </label>
    @if (invalid()) {
      <p class="mt-1 text-xs text-error" role="alert">{{ i18n.t('money.invalid', { example: example() }) }}</p>
    }
  `,
  host: { class: 'block' }
})
export class UiMoneyInput {
  protected readonly i18n = inject(I18nService);
  private readonly pref = inject(UserPreferenceService).pref;

  readonly value = model<number | null>(null);
  readonly invalid = model(false);
  readonly disabled = input(false);
  // cifre dopo la virgola, se non quelle delle preferenze
  readonly decimals = input<number | null>(null);
  readonly inputId = input('');
  // per chi legge lo schermo, quando accanto non c'è un <label for>
  readonly label = input<string | null>(null);

  protected readonly text = signal('');
  protected readonly symbol = computed(() => currencySymbol(this.pref()));
  protected readonly example = computed(() => {
    this.pref();
    return formatAmount(1234.5, this.places());
  });

  private readonly places = computed(() => this.decimals() ?? this.pref().currencyDecimals);

  constructor() {
    // valore arrivato da fuori: si riscrive il testo, ma non mentre è già quello che l'utente sta scrivendo
    effect(() => {
      const value = this.value();
      const shown = untracked(() => this.read(this.text()));
      if (value !== (shown ?? null)) {
        this.text.set(value === null ? '' : formatAmount(value, untracked(this.places)));
        this.invalid.set(false);
      }
    });
  }

  protected onInput(text: string): void {
    this.text.set(text);
    const n = this.read(text);
    this.value.set(n ?? null);
    // durante la scrittura non si segnala niente, ma un errore già mostrato sparisce appena il testo è a posto
    if (n !== undefined) this.invalid.set(false);
  }

  protected tidy(): void {
    const n = this.read(this.text());
    this.invalid.set(n === undefined);
    if (n !== undefined) this.text.set(n === null ? '' : formatAmount(n, this.places()));
  }

  private read(text: string): number | null | undefined {
    const n = parseAmount(text, this.pref().decimalSeparator);
    return n == null ? n : Number(n.toFixed(this.places()));
  }
}
