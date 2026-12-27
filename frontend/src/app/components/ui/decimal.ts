import { Directive, ElementRef, forwardRef, inject, signal } from '@angular/core';
import { ControlValueAccessor, NG_VALIDATORS, NG_VALUE_ACCESSOR, ValidationErrors, Validator } from '@angular/forms';

import { parseAmount } from '../../core/parse-amount';
import { UserPreferenceService } from '../../services/user-preference.service';

// Un numero scritto con la virgola o col punto. Non è type="number": quello segue la lingua del browser, e in un browser
// inglese la virgola sparisce mentre si scrive ("1,5" diventa 15). Il valore è un numero, null se vuoto o non leggibile
@Directive({
  selector: 'input[appDecimal]',
  host: {
    type: 'text',
    inputmode: 'decimal',
    autocomplete: 'off',
    '[disabled]': 'disabled()',
    '[attr.aria-invalid]': 'unreadable() || null',
    '[class.input-error]': 'unreadable()',
    '(input)': 'onInput()',
    '(blur)': 'onTouched()'
  },
  providers: [
    { provide: NG_VALUE_ACCESSOR, useExisting: forwardRef(() => DecimalInput), multi: true },
    { provide: NG_VALIDATORS, useExisting: forwardRef(() => DecimalInput), multi: true }
  ]
})
export class DecimalInput implements ControlValueAccessor, Validator {
  private readonly input = inject<ElementRef<HTMLInputElement>>(ElementRef).nativeElement;
  private readonly pref = inject(UserPreferenceService).pref;

  protected readonly disabled = signal(false);
  protected readonly unreadable = signal(false);
  private onChange: (value: number | null) => void = () => undefined;
  protected onTouched: () => void = () => undefined;

  writeValue(value: unknown): void {
    const n = value === '' || value == null ? null : Number(value);
    // chi svuota una casella che vale zero sta ancora scrivendo: il testo non gli si cambia sotto le mani
    if (document.activeElement === this.input && (this.read() ?? 0) === (n ?? 0)) return;
    this.unreadable.set(false);
    this.input.value = n === null || !Number.isFinite(n) ? '' : String(n).replace('.', this.pref().decimalSeparator);
  }

  registerOnChange(fn: (value: number | null) => void): void {
    this.onChange = fn;
  }

  registerOnTouched(fn: () => void): void {
    this.onTouched = fn;
  }

  setDisabledState(disabled: boolean): void {
    this.disabled.set(disabled);
  }

  validate(): ValidationErrors | null {
    return this.read() === undefined ? { decimal: true } : null;
  }

  protected onInput(): void {
    const n = this.read();
    this.unreadable.set(n === undefined);
    this.onChange(n ?? null);
  }

  private read(): number | null | undefined {
    return parseAmount(this.input.value, this.pref().decimalSeparator);
  }
}
