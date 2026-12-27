import { Component, DestroyRef, computed, inject, viewChild } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { Router } from '@angular/router';
import { Bell, LucideAngularModule, Menu, Search } from 'lucide-angular';
import { switchMap, timer } from 'rxjs';

import { Shortcuts } from '../../core/shortcuts';
import { QuickCreateService } from '../../services/quick-create.service';
import { Shell } from '../../core/shell';
import { NotificationService } from '../../services/notification.service';
import { UserPreferenceService } from '../../services/user-preference.service';
import { PermissionService } from '../../core/permissions';
import { I18nService } from '../../services/i18n';
import { Workspace } from '../../services/workspace';
import { UiMenu } from '../ui/menu';
import { TimeTracker } from '../time-tracker/time-tracker';

const NOTIFICATION_POLL_MS = 300_000;

// Barra superiore: ricerca, cronometro, notifiche, tasti, + Nuovo. Possiede lo stream SSE delle notifiche, con in aggiunta un
// polling di riserva a 5 minuti, che copre il caso in cui l'SSE si rompa in silenzio (es. buffering di un proxy)
// :host display:contents -> il <header> diventa figlio diretto del flex .drawer-content, layout
// identico a prima della scomposizione
@Component({
  selector: 'app-topbar',
  standalone: true,
  imports: [LucideAngularModule, UiMenu, TimeTracker],
  templateUrl: './topbar.html',
  styles: ':host { display: contents; }'
})
export class Topbar {
  // service notifiche
  private readonly notificationService = inject(NotificationService);
  private readonly userPreferences = inject(UserPreferenceService);
  private readonly router = inject(Router);
  private readonly destroyRef = inject(DestroyRef);
  // servizio per la lingua
  readonly i18n = inject(I18nService);
  protected readonly shell = inject(Shell);
  protected readonly quick = inject(QuickCreateService);
  private readonly newMenu = viewChild<UiMenu>('newMenu');
  private readonly workspace = inject(Workspace);
  protected readonly permissions = inject(PermissionService);

  protected readonly notifications = this.notificationService.items;
  protected readonly unreadCount = this.notificationService.unreadCount;

  protected readonly BellIcon = Bell;
  protected readonly MenuIcon = Menu;
  protected readonly SearchIcon = Search;

  protected readonly bellLabel = computed(() => {
    const n = this.unreadCount();
    return this.i18n.t('topbar.notificationsAria') + (n > 0 ? ` (${n})` : '');
  });

  constructor() {
    this.destroyRef.onDestroy(inject(Shortcuts).add({ keys: 'n', labelKey: 'help.new', run: () => this.newMenu()?.show() }));
    this.workspace.load().pipe(takeUntilDestroyed(this.destroyRef)).subscribe();
    timer(0, NOTIFICATION_POLL_MS)
      .pipe(
        switchMap(() => this.notificationService.refresh()),
        takeUntilDestroyed(this.destroyRef)
      )
      .subscribe();

    this.notificationService.openConnection();
    this.destroyRef.onDestroy(() => this.notificationService.closeConnection());

    // preferenze di formattazione: la topbar è il primo componente montato dell'area
    // autenticata, quindi è qui che va il bootstrap. Senza, field-format resta sui DEFAULT
    // e le liste mostrano i numeri con la formattazione sbagliata
    this.userPreferences.load().pipe(takeUntilDestroyed(this.destroyRef)).subscribe();
  }

  protected markAllRead(): void {
    this.notificationService.markAllRead().pipe(takeUntilDestroyed(this.destroyRef)).subscribe();
  }

  // click su una notifica: la segna letta e, se ha un link interno (es. /o/task/{id} generato
  // dall'azione notify_user dei workflow), ci naviga. I link esterni vengono ignorati.
  protected openNotification(n: { id: string; readAt: string | null; link: string | null }): void {
    if (!n.readAt) {
      this.notificationService.markRead(n.id).pipe(takeUntilDestroyed(this.destroyRef)).subscribe();
    }
    if (n.link?.startsWith('/')) {
      this.router.navigateByUrl(n.link);
    }
  }
}
