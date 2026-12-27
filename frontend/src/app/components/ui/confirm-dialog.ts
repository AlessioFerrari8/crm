import { Component, inject } from '@angular/core';

import { ConfirmService } from '../../services/confirm.service';
import { I18nService } from '../../services/i18n';
import { UiDialog } from './dialog';

// Modal di conferma globale (montata una volta nel root), pilotata da ConfirmService.ask()
@Component({
  selector: 'ui-confirm-dialog',
  standalone: true,
  imports: [UiDialog],
  template: `
    @if (svc.pending(); as req) {
      <div class="fixed inset-0 z-[150] bg-[var(--backdrop)] flex items-start justify-center p-4 pt-32"
           (click)="svc.answer(false)">
        <div uiDialog (dismiss)="svc.answer(false)" [attr.aria-label]="req.message"
             class="w-full max-w-sm bg-base-100 border border-base-300 rounded-sm shadow-xl p-4"
             (click)="$event.stopPropagation()">
          <p class="text-sm mb-4">{{ req.message }}</p>
          <div class="flex justify-end gap-2">
            <button class="btn btn-ghost btn-sm rounded-sm" (click)="svc.answer(false)" autofocus>{{ i18n.t('common.cancel') }}</button>
            <button class="btn btn-error btn-sm rounded-sm" (click)="svc.answer(true)">{{ i18n.t('common.confirm') }}</button>
          </div>
        </div>
      </div>
    }
  `
})
export class UiConfirmDialog {
  protected readonly svc = inject(ConfirmService);
  protected readonly i18n = inject(I18nService);
}
