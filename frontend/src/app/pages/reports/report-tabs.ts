import { Component, inject } from '@angular/core';
import { RouterLink, RouterLinkActive } from '@angular/router';

import { I18nService } from '../../services/i18n';

// Report e Grafici sono una sola voce del menu
@Component({
  selector: 'app-report-tabs',
  imports: [RouterLink, RouterLinkActive],
  template: `
    <h1 class="text-2xl font-semibold mb-2">{{ i18n.t('nav.reports') }}</h1>
    <nav class="tabs tabs-border mb-4 border-b border-base-300" [attr.aria-label]="i18n.t('nav.reports')">
      <a class="tab max-lg:min-h-11" routerLink="/reports" routerLinkActive="tab-active" ariaCurrentWhenActive="page">{{ i18n.t('reports.tabTables') }}</a>
      <a class="tab max-lg:min-h-11" routerLink="/charts" routerLinkActive="tab-active" ariaCurrentWhenActive="page">{{ i18n.t('nav.charts') }}</a>
    </nav>
  `
})
export class ReportTabs {
  protected readonly i18n = inject(I18nService);
}
