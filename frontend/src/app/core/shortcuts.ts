import { DestroyRef, inject, Service } from '@angular/core';

import { dialogOpen } from '../components/ui/dialog';
import { TranslationKey } from '../services/i18n';

export interface Shortcut {
  // tasto in minuscolo, con 'mod+' per Ctrl o Cmd e 'alt+': 'n', '?', 'mod+k'
  keys: string;
  // nome per l'elenco dei tasti
  labelKey?: TranslationKey;
  // vale anche mentre si scrive o con una finestra aperta
  always?: boolean;
  run(): void;
}

// L'unico ascoltatore dei tasti della app
@Service()
export class Shortcuts {
  private readonly list: Shortcut[] = [];

  constructor() {
    const listener = (e: KeyboardEvent) => this.onKeydown(e);
    document.addEventListener('keydown', listener);
    inject(DestroyRef).onDestroy(() => document.removeEventListener('keydown', listener));
  }

  // torna la funzione che lo toglie. A parità di tasto vale l'ultimo aggiunto
  add(shortcut: Shortcut): () => void {
    this.list.push(shortcut);
    return () => {
      const at = this.list.indexOf(shortcut);
      if (at >= 0) this.list.splice(at, 1);
    };
  }

  all(): readonly Shortcut[] {
    return this.list;
  }

  private onKeydown(e: KeyboardEvent): void {
    if (e.defaultPrevented || e.repeat || e.isComposing || !e.key) return;
    const keys = (e.ctrlKey || e.metaKey ? 'mod+' : '') + (e.altKey ? 'alt+' : '') + e.key.toLowerCase();
    const found = [...this.list].reverse().find((s) => s.keys === keys);
    if (!found || (!found.always && (isTyping(e.target) || dialogOpen()))) return;
    e.preventDefault();
    found.run();
  }
}

function isTyping(target: EventTarget | null): boolean {
  return target instanceof HTMLElement && target.closest('input, textarea, select, [contenteditable]:not([contenteditable="false"])') !== null;
}
