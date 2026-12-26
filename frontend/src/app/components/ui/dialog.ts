import { afterNextRender, DestroyRef, Directive, ElementRef, inject, output } from '@angular/core';

const FOCUSABLE =
  'a[href], button:not([disabled]), input:not([disabled]):not([type=hidden]), select:not([disabled]), textarea:not([disabled]), summary, [tabindex]:not([tabindex="-1"])';

// le finestre aperte, l'ultima è quella sopra: solo lei risponde alla tastiera
const opened: UiDialog[] = [];

export function dialogOpen(): boolean {
  return opened.length > 0;
}

// Da mettere sul riquadro di una finestra che esiste solo mentre è aperta (dentro un @if). Porta dentro il focus, sul primo
// elemento con `autofocus` se c'è, lo tiene lì mentre si usa Tab e chiudendo lo rimette dov'era. Con Esc emette dismiss
@Directive({
  selector: '[uiDialog]',
  host: {
    role: 'dialog',
    'aria-modal': 'true',
    tabindex: '-1',
    class: 'outline-none',
    '(document:keydown)': 'onKeydown($event)'
  }
})
export class UiDialog {
  readonly dismiss = output<void>();

  private readonly host = inject<ElementRef<HTMLElement>>(ElementRef).nativeElement;
  private readonly before = document.activeElement;

  constructor() {
    opened.push(this);
    afterNextRender(() => {
      if (this.host.contains(document.activeElement)) return;
      (this.host.querySelector<HTMLElement>('[autofocus]') ?? this.host).focus({ preventScroll: true });
    });
    inject(DestroyRef).onDestroy(() => {
      opened.splice(opened.indexOf(this), 1);
      const active = document.activeElement;
      // se il focus è già andato altrove non lo si sposta
      const free = !active || active === document.body || this.host.contains(active);
      if (free && this.before instanceof HTMLElement && this.before.isConnected) this.before.focus({ preventScroll: true });
    });
  }

  protected onKeydown(event: Event): void {
    const e = event as KeyboardEvent;
    // defaultPrevented: il tasto è già servito a qualcosa più dentro (un menu, un elenco) o a un'altra finestra
    if (opened.at(-1) !== this || e.defaultPrevented) return;
    if (e.key === 'Escape') {
      e.preventDefault();
      this.dismiss.emit();
    } else if (e.key === 'Tab') {
      this.keepInside(e);
    }
  }

  private keepInside(e: KeyboardEvent): void {
    const items = [...this.host.querySelectorAll<HTMLElement>(FOCUSABLE)].filter((el) => el.checkVisibility?.() ?? true);
    const active = document.activeElement;
    const edge = e.shiftKey ? items[0] : items.at(-1);
    if (items.length > 0 && active !== edge && active !== this.host && this.host.contains(active)) return;
    // dal riquadro stesso Tab in avanti entra già da solo nel primo elemento
    if (active === this.host && !e.shiftKey && items.length > 0) return;
    e.preventDefault();
    ((e.shiftKey ? items.at(-1) : items[0]) ?? this.host).focus();
  }
}
