import { Component, computed, inject } from '@angular/core';
import { NavigationEnd, Router, RouterOutlet } from '@angular/router';

import { BottomBar } from './components/bottom-bar/bottom-bar';
import { CommandPalette } from './components/command-palette/command-palette';
import { CallReturnBar } from './features/timeline/call-return';
import { QuickCreate } from './components/quick-create/quick-create';
import { ShortcutHelp } from './components/shortcut-help/shortcut-help';
import { Sidebar } from './components/sidebar/sidebar';
import { Topbar } from './components/topbar/topbar';
import { UiConfirmDialog } from './components/ui/confirm-dialog';
import { UiToasts } from './components/ui/toasts';
import { Shell } from './core/shell';
import { AuthService } from './services/auth.service';
import { PwaUpdateService } from './services/pwa-update.service';
import { PwaInstallService } from './services/pwa-install.service';
import { QuickCreateService } from './services/quick-create.service';
import { toSignal } from '@angular/core/rxjs-interop';
import { filter, map } from 'rxjs';
import { Languages, LucideAngularModule } from 'lucide-angular';
import { I18nService } from './services/i18n';

// Root: ospita la shell (sidebar/topbar + contenuto via router-outlet). La shell si // mostra solo quando l'utente è autenticato;
// login/onboarding (non autenticato) rendono solo il router-outlet, senza sidebar
@Component({
  selector: 'app-root',
  imports: [RouterOutlet, Topbar, Sidebar, BottomBar, CommandPalette, CallReturnBar, ShortcutHelp, QuickCreate, UiToasts, UiConfirmDialog, LucideAngularModule],
  templateUrl: './app.html'
})
export class App {
  protected readonly i18n = inject(I18nService);
  protected readonly shell = inject(Shell);
  protected readonly quick = inject(QuickCreateService);
  protected readonly Languages = Languages;
  private readonly authenticated = inject(AuthService).isAuthenticated;
  private readonly url = toSignal(
    inject(Router).events.pipe(filter((e) => e instanceof NavigationEnd), map((e) => (e as NavigationEnd).urlAfterRedirects)),
    { initialValue: location.pathname }
  );

  // pagine senza shell anche con una sessione aperta: quelle per chi non è un utente interno e la configurazione guidata
  private readonly bare = computed(() => /^\/(portal|onboarding|q\/|nps\/|f\/)/.test(this.url()));
  protected readonly isAuthenticated = computed(() => this.authenticated() && !this.bare());

  // una volta sola, dal componente radice. Finché nessuno li chiama il compilatore non guarda nemmeno i due file,
  // ed è per questo che ng build era verde
  constructor() {
    inject(PwaUpdateService).init();
    inject(PwaInstallService).init();
  }
}
