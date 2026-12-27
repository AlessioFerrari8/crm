import { Component, ElementRef, inject, input, signal, viewChild } from '@angular/core';
import { ChevronDown, LucideAngularModule } from 'lucide-angular';

import { IconName, resolveObjectIcon } from '../../core/object-icons';

export interface MenuItem {
  label: string;
  icon?: IconName;
  danger?: boolean;
  disabled?: boolean;
  run(): void;
}

// larghezza dell'elenco, w-56
const LIST_WIDTH = 224;

// Pulsante che apre un elenco di azioni, come "Altro". Tastiera: frecce, Inizio, Fine, Esc
@Component({
  selector: 'ui-menu',
  imports: [LucideAngularModule],
  template: `
    <button #trigger type="button" class="btn btn-ghost rounded-sm" aria-haspopup="menu" [attr.aria-expanded]="open()" (click)="toggle()"
            (keydown.arrowdown)="$event.preventDefault(); show()">
      {{ label() }}
      <lucide-icon aria-hidden="true" [img]="ChevronIcon" [size]="16" />
    </button>
    @if (open()) {
      <ul role="menu" [attr.aria-label]="label()"
          class="menu absolute z-30 mt-1 w-56 bg-base-100 border border-base-300 rounded-sm shadow p-1" [class.right-0]="alignRight()">
        @for (item of items(); track item.label) {
          <li role="none">
            <button type="button" role="menuitem" class="rounded-sm max-lg:min-h-11" [class.text-error]="item.danger" [disabled]="item.disabled" (click)="pick(item)">
              @if (item.icon; as icon) {
                <lucide-icon aria-hidden="true" [img]="iconFor(icon)" [size]="16" />
              }
              {{ item.label }}
            </button>
          </li>
        }
      </ul>
    }
  `,
  host: {
    class: 'relative inline-block',
    '(document:pointerdown)': 'onOutside($event)',
    '(focusout)': 'onFocusOut($event)',
    '(keydown)': 'onKeydown($event)'
  }
})
export class UiMenu {
  readonly label = input.required<string>();
  readonly items = input.required<MenuItem[]>();

  protected readonly ChevronIcon = ChevronDown;
  protected readonly iconFor = resolveObjectIcon;
  protected readonly open = signal(false);
  protected readonly alignRight = signal(true);

  private readonly host = inject<ElementRef<HTMLElement>>(ElementRef).nativeElement;
  private readonly trigger = viewChild.required<ElementRef<HTMLButtonElement>>('trigger');

  protected toggle(): void {
    if (this.open()) this.open.set(false);
    else this.show();
  }

  protected show(): void {
    // a filo del bordo destro del pulsante, a meno che così esca dallo schermo a sinistra
    this.alignRight.set(this.host.getBoundingClientRect().right >= LIST_WIDTH + 8);
    this.open.set(true);
    setTimeout(() => this.entries()[0]?.focus());
  }

  protected pick(item: MenuItem): void {
    this.closeToTrigger();
    item.run();
  }

  protected onKeydown(event: KeyboardEvent): void {
    if (!this.open()) return;
    const entries = this.entries();
    const at = entries.indexOf(document.activeElement as HTMLElement);
    const next: Record<string, number> = {
      ArrowDown: (at + 1) % entries.length,
      ArrowUp: (at - 1 + entries.length) % entries.length,
      Home: 0,
      End: entries.length - 1
    };
    if (event.key === 'Escape') this.closeToTrigger();
    else if (event.key in next) entries[next[event.key]]?.focus();
    else return;
    event.preventDefault();
  }

  protected onOutside(event: Event): void {
    if (!this.host.contains(event.target as Node)) this.open.set(false);
  }

  protected onFocusOut(event: FocusEvent): void {
    const to = event.relatedTarget as Node | null;
    if (to && !this.host.contains(to)) this.open.set(false);
  }

  private closeToTrigger(): void {
    this.open.set(false);
    this.trigger().nativeElement.focus();
  }

  private entries(): HTMLElement[] {
    return [...this.host.querySelectorAll<HTMLElement>('[role=menuitem]:not(:disabled)')];
  }
}
