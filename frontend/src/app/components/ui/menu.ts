import { Component, ElementRef, inject, input, signal, viewChild } from '@angular/core';
import { Check, ChevronDown, LucideAngularModule } from 'lucide-angular';

import { IconName, resolveObjectIcon } from '../../core/object-icons';

export interface MenuItem {
  label: string;
  icon?: IconName;
  danger?: boolean;
  disabled?: boolean;
  // una scelta fra più: true su quella in uso, false sulle altre
  checked?: boolean;
  // titoletto sopra questa voce, dove comincia un gruppo
  heading?: string;
  run(): void;
}

// larghezze dell'elenco, w-56 e w-48
const LIST_WIDTH = 224;
const NARROW_WIDTH = 192;
const EDGE = 8;

// Pulsante che apre un elenco di azioni, come "Altro". Tastiera: frecce, Inizio, Fine, Esc
@Component({
  selector: 'ui-menu',
  imports: [LucideAngularModule],
  template: `
    <button #trigger type="button" [class]="triggerClass()" aria-haspopup="menu" [attr.aria-expanded]="open()" (click)="toggle()"
            (keydown.arrowdown)="$event.preventDefault(); show()">
      @if (icon(); as img) {
        <lucide-icon aria-hidden="true" [img]="iconFor(img)" [size]="18" />
      }
      <span class="truncate">{{ label() }}</span>
      @if (chevron()) {
        <lucide-icon aria-hidden="true" [img]="ChevronIcon" [size]="16" class="shrink-0" />
      }
    </button>
    @if (open()) {
      <ul role="menu" [attr.aria-label]="label()"
           class="menu flex-nowrap absolute z-30 max-h-[70vh] overflow-y-auto bg-base-100 border border-base-300 rounded-sm shadow p-1 text-base-content"
          [class.w-56]="!narrow()" [class.w-48]="narrow()" [class.right-0]="alignRight() && !center()" [class.left-1/2]="center()" [class.-translate-x-1/2]="center()" [class.mt-1]="!up()" [class.mb-1]="up()" [class.bottom-full]="up()">
        @for (item of items(); track $index) {
          @if (item.heading) {
            <li role="presentation" class="menu-title px-3 pt-2 pb-1 text-xs font-medium">{{ item.heading }}</li>
          }
          <li role="none">
            <button type="button" [attr.role]="item.checked === undefined ? 'menuitem' : 'menuitemradio'" [attr.aria-checked]="item.checked ?? null" class="rounded-sm max-lg:min-h-11 content-center" [class.text-error]="item.danger" [disabled]="item.disabled" (click)="pick(item)">
              @if (item.icon; as icon) {
                <lucide-icon aria-hidden="true" [img]="iconFor(icon)" [size]="16" />
              }
              <span class="flex-1">{{ item.label }}</span>
              @if (item.checked) {
                <lucide-icon aria-hidden="true" [img]="CheckIcon" [size]="16" />
              }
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
  readonly icon = input<IconName | null>(null);
  readonly chevron = input(true);
  // l'elenco si apre verso l'alto: per i pulsanti in fondo allo schermo
  readonly up = input(false);
  // al centro del pulsante invece che a filo: per la barra del telefono
  readonly center = input(false);
  // elenco più stretto: per il menu laterale
  readonly narrow = input(false);
  readonly triggerClass = input('btn btn-ghost rounded-sm');

  protected readonly ChevronIcon = ChevronDown;
  protected readonly CheckIcon = Check;
  protected readonly iconFor = resolveObjectIcon;
  protected readonly open = signal(false);
  protected readonly alignRight = signal(true);

  private readonly host = inject<ElementRef<HTMLElement>>(ElementRef).nativeElement;
  private readonly trigger = viewChild.required<ElementRef<HTMLButtonElement>>('trigger');

  protected toggle(): void {
    if (this.open()) this.open.set(false);
    else this.show();
  }

  show(): void {
    // a filo del bordo destro del pulsante, a meno che così esca dallo spazio visibile a sinistra
    const width = this.narrow() ? NARROW_WIDTH : LIST_WIDTH;
    const rect = this.host.getBoundingClientRect();
    const [left, right] = this.visibleRange(rect);
    const rightStart = rect.right - width;
    const leftStart = rect.left;
    const fitsRight = rightStart >= left + EDGE && rect.right <= right - EDGE;
    const fitsLeft = leftStart >= left + EDGE && leftStart + width <= right - EDGE;
    const spill = (start: number) => Math.max(0, left + EDGE - start) + Math.max(0, start + width - (right - EDGE));
    this.alignRight.set(fitsRight || (!fitsLeft && spill(rightStart) <= spill(leftStart)));
    this.open.set(true);
    setTimeout(() => this.entries()[0]?.focus());
  }

  // spazio orizzontale in cui l'elenco si vede: viewport, contenitori che tagliano e barra laterale
  private visibleRange(host: DOMRect): [number, number] {
    let left = 0;
    let right = document.documentElement.clientWidth || window.innerWidth;
    for (let el = this.host.parentElement; el && el !== document.documentElement; el = el.parentElement) {
      const style = getComputedStyle(el);
      const ox = style.overflowX || style.overflow;
      const oy = style.overflowY || style.overflow;
      const clips = (ox && ox !== 'visible') || (oy && oy !== 'visible');
      if (!clips) continue;
      const box = el.getBoundingClientRect();
      left = Math.max(left, box.left + el.clientLeft);
      right = Math.min(right, box.left + el.clientLeft + (el.clientWidth || box.width));
    }
    const side = document.querySelector('.drawer-side');
    const panel = side?.querySelector('aside');
    if (side && panel && !side.contains(this.host) && getComputedStyle(side).visibility !== 'hidden' && getComputedStyle(panel).visibility !== 'hidden') {
      const box = panel.getBoundingClientRect();
      if (box.width > 0 && box.right > 0 && box.right <= host.left + 1) left = Math.max(left, box.right);
    }
    return [left, right];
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
    return [...this.host.querySelectorAll<HTMLElement>('[role^=menuitem]:not(:disabled)')];
  }
}
