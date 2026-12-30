import { Component, inject, input } from '@angular/core';

import { UiButton } from '../../components/ui/button';
import { I18nService } from '../../services/i18n';
import { ComposerState } from './composer-state';

// La riga in fondo a una scheda del compositore: a sinistra i campi minori, a destra Annulla e il pulsante che salva
@Component({
  selector: 'app-composer-footer',
  imports: [UiButton],
  template: `
    <div class="flex flex-1 flex-wrap items-center gap-x-4 gap-y-1"><ng-content /></div>
    <div class="ml-auto flex items-center gap-1">
      <ui-button variant="ghost" [small]="true" (click)="composer.discard(tab())">{{ i18n.t('common.cancel') }}</ui-button>
      <ui-button type="submit" [small]="true" [loading]="composer.saving()" [disabled]="disabled()" [title]="i18n.t('timeline.saveKeys')">{{ label() }}</ui-button>
    </div>
  `,
  host: { class: 'flex flex-wrap items-center gap-2' }
})
export class ComposerFooter {
  protected readonly i18n = inject(I18nService);
  protected readonly composer = inject(ComposerState);

  readonly tab = input.required<string>();
  readonly label = input.required<string>();
  readonly disabled = input(false);
}
