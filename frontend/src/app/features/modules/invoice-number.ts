import { HttpErrorResponse } from '@angular/common/http';
import { Component, computed, DestroyRef, inject, input, output, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';

import { UiButton } from '../../components/ui/button';
import { UiModal } from '../../components/ui/modal';
import { I18nService, TranslationKey } from '../../services/i18n';
import { invoiceNumber, parseLastInvoice } from '../setup/setup.models';
import { InvoiceNumbering, ModulesService } from './modules.service';

// La stessa domanda della configurazione guidata, per chi accende le fatture dopo o vuole correggere il numero
@Component({
  selector: 'app-invoice-number',
  imports: [UiButton, UiModal],
  template: `
    <ui-modal size="sm" [title]="i18n.t('setup.lastInvoice')" (close)="close.emit()">
      <form (submit)="save($event)">
        <input id="last-invoice" inputmode="numeric" class="input h-11 w-40 rounded-sm tabular-nums" autocomplete="off" maxlength="6" [value]="last()"
               (input)="last.set($any($event.target).value)" [attr.aria-label]="i18n.t('setup.lastInvoice')" [attr.aria-invalid]="!!problem()" aria-describedby="last-invoice-next" />
        <p class="mt-1 text-xs text-error empty:hidden" role="alert">{{ problem() }}</p>
        <p id="last-invoice-next" class="mt-1 text-sm font-medium tabular-nums empty:hidden">{{ preview() }}</p>
        <div class="mt-4 flex flex-wrap justify-end gap-2">
          @if (numbering().lastUsed === null) {
            <ui-button variant="ghost" [small]="true" [disabled]="busy()" (click)="start(1)">{{ i18n.t('setup.lastInvoiceNone') }}</ui-button>
          }
          <ui-button type="submit" [small]="true" [loading]="busy()">{{ i18n.t('common.save') }}</ui-button>
        </div>
      </form>
    </ui-modal>
  `
})
export class InvoiceNumberDialog {
  protected readonly i18n = inject(I18nService);
  private readonly service = inject(ModulesService);
  private readonly destroyRef = inject(DestroyRef);

  readonly numbering = input.required<InvoiceNumbering>();
  readonly saved = output<InvoiceNumbering>();
  readonly close = output<void>();

  protected readonly last = signal('');
  protected readonly busy = signal(false);
  private readonly wrong = signal<TranslationKey | null>(null);
  private readonly refused = signal('');
  protected readonly problem = computed(() => (this.wrong() ? this.i18n.t(this.wrong()!) : this.refused()));

  protected readonly preview = computed(() => {
    const last = parseLastInvoice(this.last());
    return last ? this.i18n.t('setup.nextInvoice', { number: invoiceNumber(this.numbering().example, last, new Date().getFullYear()) }) : '';
  });

  protected save(event: Event): void {
    event.preventDefault();
    const last = parseLastInvoice(this.last());
    this.wrong.set(last === null || last === undefined ? 'setup.lastInvoiceWrong' : null);
    if (last !== null && last !== undefined) this.start(last + 1);
  }

  protected start(next: number): void {
    if (this.busy()) return;
    this.busy.set(true);
    this.refused.set('');
    this.service
      .startInvoices(next)
      .pipe(takeUntilDestroyed(this.destroyRef))
      .subscribe({
        next: (numbering) => this.saved.emit(numbering),
        error: (err: unknown) => {
          this.busy.set(false);
          this.refused.set((err instanceof HttpErrorResponse && err.error?.message) || this.i18n.t('setup.failed'));
        }
      });
  }
}
