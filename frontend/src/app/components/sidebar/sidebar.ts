import { Component, computed, DestroyRef, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { Router, RouterLink, RouterLinkActive } from '@angular/router';
import { ChevronDown, ChevronRight, LucideAngularModule, PanelLeftClose, Settings, Sun } from 'lucide-angular';

import { NavEntry, NavSection, NavService } from '../../core/nav';
import { Shell } from '../../core/shell';
import { AuthService } from '../../services/auth.service';
import { I18nService } from '../../services/i18n';
import { ObjectTypeService } from '../../services/object-type.service';
import { ThemeService } from '../../services/theme.service';
import { UserPreferenceService } from '../../services/user-preference.service';
import { Workspace } from '../../services/workspace';
import { MenuItem, UiMenu } from '../ui/menu';

const GROUPS_KEY = 'nav-groups';

// Il menu: gruppi con un titolo, parole sempre visibili. Su schermo grande si può nascondere del tutto, sul telefono è un
// pannello. L'host è direttamente l'elemento .drawer-side di daisyUI
@Component({
  selector: 'app-sidebar',
  imports: [RouterLink, RouterLinkActive, LucideAngularModule, UiMenu],
  templateUrl: './sidebar.html',
  host: { class: 'drawer-side z-30' }
})
export class Sidebar {
  protected readonly i18n = inject(I18nService);
  protected readonly nav = inject(NavService);
  protected readonly shell = inject(Shell);
  protected readonly workspace = inject(Workspace);
  private readonly auth = inject(AuthService);
  private readonly theme = inject(ThemeService);
  private readonly preferences = inject(UserPreferenceService);
  private readonly router = inject(Router);
  private readonly destroyRef = inject(DestroyRef);

  protected readonly user = this.auth.user;
  protected readonly TodayIcon = Sun;
  protected readonly SettingsIcon = Settings;
  protected readonly HideIcon = PanelLeftClose;
  protected readonly OpenIcon = ChevronDown;
  protected readonly ClosedIcon = ChevronRight;
  protected readonly entryClass = 'flex items-center gap-2 rounded-sm px-2 min-h-11 lg:min-h-8 text-sm hover:bg-base-200';

  // il nome del pulsante lo leggono solo gli screen reader: nella riga c'è già quello della voce
  protected readonly moveClass =
    'flex size-11 items-center justify-center rounded-sm cursor-pointer text-base-content/60 hover:bg-base-300 [&>span]:sr-only ' +
    'lg:size-8 lg:opacity-0 lg:group-hover/entry:opacity-100 focus-visible:opacity-100 aria-expanded:opacity-100';

  // gruppi aperti o chiusi a mano; gli altri stanno aperti, tranne "Altro"
  private readonly groups = signal<Partial<Record<NavSection['id'], boolean>>>(readGroups());

  protected readonly userMenu = computed<MenuItem[]>(() => {
    const t = this.i18n;
    const lang = t.lang();
    const theme = this.theme.choice();
    return [
      { label: t.t('topbar.myPreferences'), icon: 'settings', run: () => this.open('/settings/preferences') },
      { label: t.t('lang.it'), heading: t.t('topbar.langAria'), checked: lang === 'it', run: () => this.preferences.setLanguage('it') },
      { label: t.t('lang.en'), checked: lang === 'en', run: () => this.preferences.setLanguage('en') },
      { label: t.t('theme.light'), heading: t.t('theme.title'), checked: theme === 'light', run: () => this.preferences.setTheme('light') },
      { label: t.t('theme.dark'), checked: theme === 'dark', run: () => this.preferences.setTheme('dark') },
      { label: t.t('theme.system'), checked: theme === 'system', run: () => this.preferences.setTheme('system') },
      { label: t.t('topbar.logout'), heading: this.user()?.email, run: () => this.logout() }
    ];
  });

  constructor() {
    inject(ObjectTypeService).load().pipe(takeUntilDestroyed(this.destroyRef)).subscribe();
  }

  protected isOpen(id: NavSection['id']): boolean {
    return this.groups()[id] ?? id !== 'other';
  }

  protected toggle(id: NavSection['id']): void {
    this.groups.update((g) => ({ ...g, [id]: !this.isOpen(id) }));
    localStorage.setItem(GROUPS_KEY, JSON.stringify(this.groups()));
  }

  // sul telefono, scelta una voce, il pannello si richiude
  protected closeOnNavigate(event: Event): void {
    if ((event.target as HTMLElement).closest('a')) this.shell.drawer.set(false);
  }

  // l'unica scelta possibile da dove la voce sta adesso
  protected moveMenu(entry: NavEntry, section: NavSection['id']): MenuItem[] {
    const first = section !== 'first';
    // se il server rifiuta, il motivo lo dice l'avviso comune
    return [{ label: this.i18n.t(first ? 'nav.moveFirst' : 'nav.moveOther'), run: () => this.nav.move(entry.id, first).subscribe({ error: () => undefined }) }];
  }

  private open(url: string): void {
    this.shell.drawer.set(false);
    this.router.navigateByUrl(url);
  }

  private logout(): void {
    this.auth
      .logout()
      .pipe(takeUntilDestroyed(this.destroyRef))
      .subscribe(() => {
        // le preferenze sono per utente: senza reset chi entra dopo vedrebbe quelle di prima finché non arrivano le sue
        this.preferences.reset();
        this.shell.drawer.set(false);
        this.router.navigate(['/login']);
      });
  }
}

function readGroups(): Partial<Record<NavSection['id'], boolean>> {
  try {
    return JSON.parse(localStorage.getItem(GROUPS_KEY) ?? '{}') ?? {};
  } catch {
    return {};
  }
}
