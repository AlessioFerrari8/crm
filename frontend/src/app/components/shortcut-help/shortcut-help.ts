import { Component, computed, DestroyRef, inject } from '@angular/core';
import { Router } from '@angular/router';

import { NavService } from '../../core/nav';
import { Shell } from '../../core/shell';
import { Shortcut, Shortcuts } from '../../core/shortcuts';
import { I18nService } from '../../services/i18n';
import { UiModal } from '../ui/modal';

// I tasti che valgono su ogni pagina, e il loro elenco
@Component({
  selector: 'app-shortcut-help',
  imports: [UiModal],
  template: `
    @if (shell.help()) {
      <ui-modal [title]="i18n.t('help.title')" size="sm" (close)="shell.help.set(false)">
        <dl class="grid grid-cols-[1fr_auto] items-center gap-y-2 text-sm">
          @for (s of list(); track s.keys) {
            <dt>{{ i18n.t(s.labelKey!) }}</dt>
            <dd class="flex justify-end gap-1">
              @for (key of keysOf(s); track $index) {
                <kbd class="kbd kbd-sm">{{ key }}</kbd>
              }
            </dd>
          }
        </dl>
      </ui-modal>
    }
  `
})
export class ShortcutHelp {
  protected readonly i18n = inject(I18nService);
  protected readonly shell = inject(Shell);
  private readonly shortcuts = inject(Shortcuts);

  // riletto a ogni apertura: le pagine aggiungono i loro. A parità di tasto vale l'ultimo
  protected readonly list = computed(() => {
    if (!this.shell.help()) return [];
    const named = this.shortcuts.all().filter((s) => s.labelKey);
    return named.filter((s, i) => !named.slice(i + 1).some((other) => other.keys === s.keys));
  });

  constructor() {
    const router = inject(Router);
    const nav = inject(NavService);
    const go = (url: string, allowed: () => boolean) => () => void (allowed() && router.navigateByUrl(url));
    const page = (id: string) => () => nav.pages().some((p) => p.id === id);
    const type = (key: string) => () => nav.types().some((t) => t.id === key);
    const offs = [
      this.shortcuts.add({ keys: 'g o', labelKey: 'help.today', run: go('/', () => true) }),
      this.shortcuts.add({ keys: 'g c', labelKey: 'help.customers', run: go('/customers', page('customers')) }),
      this.shortcuts.add({ keys: 'g a', labelKey: 'help.tasks', run: go('/o/task', type('task')) }),
      this.shortcuts.add({ keys: 'g f', labelKey: 'help.invoices', run: go('/o/invoice', type('invoice')) }),
      this.shortcuts.add({ keys: '[', labelKey: 'help.menu', run: () => this.shell.toggleSidebar() }),
      this.shortcuts.add({ keys: '?', labelKey: 'help.title', run: () => this.shell.help.set(true) })
    ];
    inject(DestroyRef).onDestroy(() => offs.forEach((off) => off()));
  }

  protected keysOf(s: Shortcut): string[] {
    return s.keys.replace('mod+', 'Ctrl ').replace('alt+', 'Alt ').split(' ').map((k) => (k.length === 1 ? k.toUpperCase() : k));
  }
}
