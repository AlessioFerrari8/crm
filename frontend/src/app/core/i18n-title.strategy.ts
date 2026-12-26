import { effect, inject, Injectable } from "@angular/core";
import { Title } from "@angular/platform-browser";
import { RouterStateSnapshot, TitleStrategy } from "@angular/router";
import { I18nService, TranslationKey } from "../services/i18n";
import { pageTitle } from "./brand";

// pagine aperte dai clienti dell'azienda: il nome del gestionale non li riguarda
const CUSTOMER_PAGES = new Set(['route.nps', 'route.quote', 'route.portal', 'route.publicForm']);

// le rotte hanno title: 'route.login' (una chiave); qui la chiave diventa il titolo della scheda e si riscrive da sola quando
// l'utente cambia lingua
@Injectable({ providedIn: 'root' })
export class I18nTitleStrategy extends TitleStrategy {
  private readonly title = inject(Title);
  private readonly i18n = inject(I18nService);
  private key: string | undefined;

  constructor() {
    super();
    effect(() => {
      this.i18n.lang();
      // senza chiave il titolo lo ha scritto la pagina (es. la lista record): non va sovrascritto
      if (this.key) this.apply();
    });
  }

  override updateTitle(snapshot: RouterStateSnapshot): void {
    this.key = this.buildTitle(snapshot);
    this.apply();
  }

  private apply(): void {
    const page = this.key ? this.i18n.t(this.key as TranslationKey) : null;
    this.title.setTitle(page && CUSTOMER_PAGES.has(this.key!) ? page : pageTitle(page));
  }
}

