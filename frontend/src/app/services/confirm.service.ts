import { inject, Injectable, Service, signal, WritableSignal } from '@angular/core';
import { I18nService } from './i18n';

interface ConfirmRequest {
  message: string;
  resolve: (confirmed: boolean) => void;
}

// Sostituisce i confirm() nativi del browser con una modal propria (ui-confirm-dialog nel root): ask(msg) risolve true/false.
// Una richiesta alla volta (le conferme sono per natura modali)
@Service()
export class ConfirmService {
  readonly pending: WritableSignal<ConfirmRequest | null> = signal(null);

  ask(message: string): Promise<boolean> {
    return new Promise((resolve) => this.pending.set({ message, resolve }));
  }

  answer(confirmed: boolean): void {
    this.pending()?.resolve(confirmed);
    this.pending.set(null);
  }
}
