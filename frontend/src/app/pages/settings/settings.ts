import { Component, computed, effect, inject } from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { NavigationEnd, Router, RouterLink, RouterLinkActive, RouterOutlet } from '@angular/router';
import { ChevronRight, LucideAngularModule } from 'lucide-angular';
import { filter, map } from 'rxjs';

import { SETTINGS_PAGES, SettingsGroup, SettingsPagesService } from '../../core/settings-pages';
import { smallScreen } from '../../core/viewport';
import { I18nService, TranslationKey } from '../../services/i18n';

// Cornice delle impostazioni: elenco a sinistra e pagina accanto; su telefono prima l'elenco, poi la pagina.
// Le pagine sono in core/settings-pages.ts
@Component({
  selector: 'app-settings',
  standalone: true,
  imports: [RouterLink, RouterLinkActive, RouterOutlet, LucideAngularModule],
  templateUrl: './settings.html'
})
export class Settings {
  protected readonly i18n = inject(I18nService);
  private readonly router = inject(Router);
  protected readonly groups = inject(SettingsPagesService).groups;
  protected readonly small = smallScreen();
  protected readonly ChevronIcon = ChevronRight;

  protected readonly groupLabel: Record<SettingsGroup, TranslationKey> = {
    company: 'settings.group.company',
    people: 'settings.group.people',
    customise: 'settings.group.customise',
    connections: 'settings.group.connections',
    me: 'settings.group.me'
  };

  private readonly url = toSignal(
    this.router.events.pipe(filter((e) => e instanceof NavigationEnd), map((e) => e.urlAfterRedirects)),
    { initialValue: this.router.url }
  );

  // null su /settings
  protected readonly page = computed(() => {
    const path = this.url().split(/[?#]/)[0].split('/')[2];
    return SETTINGS_PAGES.find((p) => p.path === path) ?? null;
  });

  constructor() {
    // con l'elenco sempre in vista /settings lascerebbe vuoto il resto: si apre la prima pagina
    effect(() => {
      const first = this.groups()[0]?.pages[0];
      if (!this.small() && !this.page() && first) {
        void this.router.navigate(['/settings', first.path], { replaceUrl: true });
      }
    });
  }
}
