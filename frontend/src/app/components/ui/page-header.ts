import { Component, computed, inject, input } from '@angular/core';

import { I18nService } from '../../services/i18n';
import { UiButton } from './button';
import { MenuItem, UiMenu } from './menu';

export interface PageAction extends MenuItem {
  // la cosa che si viene a fare su questa pagina: una sola. Le altre finiscono in "Altro"
  primary?: boolean;
}

// Testata di una pagina: titolo, quanti elementi ci sono, azioni
@Component({
  selector: 'ui-page-header',
  imports: [UiButton, UiMenu],
  template: `
    <div class="flex flex-wrap items-center justify-between gap-2 mb-4">
      <h1 class="text-2xl font-semibold">
        {{ title() }}
        @if (count() !== null) {
          <span class="ml-1 text-base font-normal text-base-content/60 tabular-nums">{{ countText() }}</span>
        }
      </h1>
      <div class="flex items-center gap-2">
        @if (others().length > 0) {
          <ui-menu [label]="i18n.t('common.more')" [items]="others()" />
        }
        @if (primary(); as action) {
          <ui-button [small]="true" [disabled]="action.disabled ?? false" (click)="action.disabled || action.run()">{{ action.label }}</ui-button>
        }
      </div>
    </div>
  `,
  host: { class: 'block' }
})
export class UiPageHeader {
  protected readonly i18n = inject(I18nService);

  readonly title = input.required<string>();
  readonly count = input<number | null>(null);
  readonly actions = input<PageAction[]>([]);

  protected readonly countText = computed(() => this.count()?.toLocaleString(this.i18n.locale()));
  protected readonly primary = computed(() => this.actions().find((a) => a.primary) ?? null);
  protected readonly others = computed(() => this.actions().filter((a) => a !== this.primary()));
}
