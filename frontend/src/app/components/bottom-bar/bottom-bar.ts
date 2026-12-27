import { Component, computed, inject } from '@angular/core';
import { RouterLink, RouterLinkActive } from '@angular/router';
import { LucideAngularModule, Menu, SquareCheckBig, Sun, Users } from 'lucide-angular';

import { NavService } from '../../core/nav';
import { Shell } from '../../core/shell';
import { I18nService } from '../../services/i18n';
import { QuickCreateService } from '../../services/quick-create.service';
import { UiMenu } from '../ui/menu';

// Barra in fondo, solo sul telefono: le cose di tutti i giorni a portata di pollice
@Component({
  selector: 'app-bottom-bar',
  imports: [RouterLink, RouterLinkActive, LucideAngularModule, UiMenu],
  template: `
    <nav class="lg:hidden fixed inset-x-0 bottom-0 z-20 flex border-t border-base-300 bg-base-100 pb-[env(safe-area-inset-bottom)]" [attr.aria-label]="i18n.t('bottom.aria')">
      <a routerLink="/" [routerLinkActiveOptions]="{ exact: true }" routerLinkActive="text-primary font-medium" ariaCurrentWhenActive="page" [class]="item">
        <lucide-icon aria-hidden="true" [img]="TodayIcon" [size]="18" /> {{ i18n.t('nav.home') }}
      </a>
      @if (customers()) {
        <a routerLink="/customers" routerLinkActive="text-primary font-medium" ariaCurrentWhenActive="page" [class]="item">
          <lucide-icon aria-hidden="true" [img]="CustomersIcon" [size]="18" /> {{ i18n.t('nav.group.customers') }}
        </a>
      }
      @if (quick.items().length > 0) {
        <ui-menu class="flex-1 min-w-0" [label]="i18n.t('bottom.new')" icon="plus" [items]="quick.items()" [chevron]="false" [up]="true" [center]="true" [triggerClass]="item" />
      }
      @if (tasks(); as t) {
        <a [routerLink]="t.route" routerLinkActive="text-primary font-medium" ariaCurrentWhenActive="page" [class]="item">
          <lucide-icon aria-hidden="true" [img]="TasksIcon" [size]="18" /> <span class="max-w-full truncate">{{ t.label }}</span>
        </a>
      }
      <button type="button" [class]="item" [attr.aria-expanded]="shell.drawer()" (click)="shell.drawer.set(true)">
        <lucide-icon aria-hidden="true" [img]="MenuIcon" [size]="18" /> {{ i18n.t('nav.menu') }}
      </button>
    </nav>
  `
})
export class BottomBar {
  protected readonly i18n = inject(I18nService);
  protected readonly shell = inject(Shell);
  protected readonly quick = inject(QuickCreateService);
  private readonly nav = inject(NavService);

  protected readonly TodayIcon = Sun;
  protected readonly CustomersIcon = Users;
  protected readonly TasksIcon = SquareCheckBig;
  protected readonly MenuIcon = Menu;
  protected readonly item = 'flex flex-1 w-full min-w-0 h-14 flex-col items-center justify-center gap-0.5 text-xs cursor-pointer';

  protected readonly customers = computed(() => this.nav.pages().some((p) => p.id === 'customers'));
  protected readonly tasks = computed(() => this.nav.types().find((t) => t.id === 'task') ?? null);
}
