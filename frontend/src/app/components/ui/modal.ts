import { Component, inject, input, output } from '@angular/core';

import { I18nService } from '../../services/i18n';
import { UiDialog } from './dialog';

// Finestra al centro della pagina, con titolo e pulsante di chiusura. È aperta finché esiste:
//   @if (open()) { <ui-modal [title]="..." (close)="open.set(false)">...</ui-modal> }
@Component({
  selector: 'ui-modal',
  imports: [UiDialog],
  template: `
    <div class="fixed inset-0 z-[90] flex items-start justify-center p-4 sm:pt-20">
      <div class="absolute inset-0 bg-[var(--backdrop)]" (click)="close.emit()"></div>
      <div uiDialog (dismiss)="close.emit()" [attr.aria-label]="title()"
           class="relative w-full bg-base-100 border border-base-300 rounded-sm shadow-xl"
           [class.max-w-sm]="size() === 'sm'" [class.max-w-xl]="size() === 'md'" [class.max-w-2xl]="size() === 'lg'">
        <div class="flex items-center justify-between border-b border-base-300 px-4 py-3">
          <h2 class="font-semibold">{{ title() }}</h2>
          <button type="button" class="btn btn-ghost btn-xs rounded-sm" (click)="close.emit()" [attr.aria-label]="i18n.t('common.close')">✕</button>
        </div>
        <div class="p-4 max-h-[80vh] sm:max-h-[70vh] overflow-y-auto">
          <ng-content />
        </div>
      </div>
    </div>
  `
})
export class UiModal {
  protected readonly i18n = inject(I18nService);

  readonly title = input.required<string>();
  readonly size = input<'sm' | 'md' | 'lg'>('md');
  readonly close = output<void>();
}
