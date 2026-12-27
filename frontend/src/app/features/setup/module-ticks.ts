import { Component, computed, inject, input, output } from '@angular/core';

import { I18nService } from '../../services/i18n';
import { AppModule } from '../modules/modules.models';

// I moduli da spuntare. Con `compare` dice anche quanto c'è dentro e che cosa cambia rispetto a oggi
@Component({
  selector: 'app-module-ticks',
  template: `
    <ul class="divide-y divide-base-300 rounded-sm border border-base-300 bg-base-100">
      @for (m of rows(); track m.key) {
        <li>
          <label class="flex min-h-11 items-center gap-3 px-3 py-2 text-sm" [class.cursor-pointer]="!m.alwaysOn" [class.hover:bg-base-200/50]="!m.alwaysOn">
            <input type="checkbox" class="checkbox checkbox-primary checkbox-sm shrink-0" [checked]="on().has(m.key)" [disabled]="m.alwaysOn"
                   [attr.aria-label]="m.name" [attr.aria-describedby]="'tick-' + m.key" (change)="toggle.emit(m.key)" />
            <span class="flex min-w-0 flex-1 flex-wrap items-baseline justify-between gap-x-3" [id]="'tick-' + m.key">
              <span class="min-w-0 flex-1 basis-56">
                <span class="block font-medium">{{ m.name }}</span>
                <span class="block text-base-content/70">{{ m.description }}</span>
              </span>
              @if (compare()) {
                <span class="shrink-0 tabular-nums text-base-content/70">
                  @if (change(m); as text) {
                    <span class="font-medium text-base-content">{{ text }}</span> ·
                  }
                  {{ count(m) }}
                </span>
              }
            </span>
          </label>
        </li>
      }
    </ul>
  `,
  host: { class: 'block' }
})
export class ModuleTicks {
  private readonly i18n = inject(I18nService);

  readonly modules = input.required<AppModule[]>();
  readonly on = input.required<ReadonlySet<string>>();
  readonly compare = input(false);
  readonly toggle = output<string>();

  protected readonly rows = computed(() => (this.compare() ? this.modules() : this.modules().filter((m) => !m.alwaysOn)));

  protected change(m: AppModule): string | null {
    if (m.alwaysOn) return this.i18n.t('modules.alwaysOn');
    if (m.enabled === this.on().has(m.key)) return null;
    return this.i18n.t(m.enabled ? 'simplify.turnsOff' : 'simplify.turnsOn');
  }

  protected count(m: AppModule): string {
    return m.records === 1 ? this.i18n.t('simplify.record') : this.i18n.t('simplify.records', { n: m.records.toLocaleString(this.i18n.locale()) });
  }
}
