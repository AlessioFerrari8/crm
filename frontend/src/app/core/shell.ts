import { Service, signal } from '@angular/core';

const SIDEBAR_KEY = 'sidebar';

// Che cosa è aperto intorno alla pagina: menu, ricerca, elenco dei tasti
@Service()
export class Shell {
  // menu nascosto del tutto, solo su schermo grande. Si ricorda
  private readonly hidden = signal(localStorage.getItem(SIDEBAR_KEY) === 'hidden');
  readonly sidebarHidden = this.hidden.asReadonly();
  // sul telefono il menu è un pannello sopra la pagina
  readonly drawer = signal(false);
  readonly search = signal(false);
  readonly help = signal(false);

  toggleSidebar(): void {
    this.hidden.update((v) => !v);
    localStorage.setItem(SIDEBAR_KEY, this.hidden() ? 'hidden' : 'shown');
  }
}
