import { Component, inject } from '@angular/core';

import { I18nService } from '../../services/i18n';

// Al posto di un elenco che il ruolo non può leggere, per chi scrive l'indirizzo a mano
@Component({
  selector: 'app-no-access',
  template: `<p class="max-w-prose py-6">{{ i18n.t('access.none') }}</p>`
})
export class NoAccess {
  protected readonly i18n = inject(I18nService);
}
