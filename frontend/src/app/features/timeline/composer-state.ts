import { computed, effect, inject, Injectable, signal, WritableSignal } from '@angular/core';
import { Observable } from 'rxjs';

import { RecordContext } from '../../core/record-context';
import { AuthService } from '../../services/auth.service';
import { I18nService, TranslationKey } from '../../services/i18n';
import { ToastService } from '../../services/toast.service';
import { ActivitiesService } from './activities.service';
import { draftKey, keepDraft, readDraft } from './composer-draft';
import { COMPOSER_TABS } from './composer-tabs';

// Il compositore della scheda aperta. Vive accanto a RecordContext: lo apre anche chi sta fuori, il riassunto e il flusso
@Injectable()
export class ComposerState {
  private readonly ctx = inject(RecordContext);
  private readonly auth = inject(AuthService);
  private readonly activities = inject(ActivitiesService);
  private readonly toasts = inject(ToastService);
  private readonly i18n = inject(I18nService);

  // le schede che ha chi guarda, su questo record
  readonly tabs = computed(() => COMPOSER_TABS.filter((t) => t.when(this.ctx)));
  // la scheda in uso; null: chiuso
  readonly tab = signal<string | null>(null);
  // sul telefono sta in un foglio, che si apre e si chiude
  readonly sheet = signal(false);
  // l'evento del calendario di cui si scrive l'esito
  readonly event = signal<string | null>(null);
  readonly saving = signal(false);
  // chi l'ha aperto vuole scrivere: il cursore va nel primo campo. Una bozza ritrovata invece non sposta niente
  focus = false;

  private key = '';

  // un record appena aperto: si riparte dalla sua bozza
  start(): void {
    this.key = draftKey(this.auth.user()?.userId ?? '', this.ctx.recordId());
    this.tab.set(Object.keys(readDraft(this.key)).at(-1) ?? null);
    this.sheet.set(false);
    this.event.set(null);
    this.saving.set(false);
    this.focus = false;
  }

  show(tab: string, event: string | null = null): void {
    this.focus = true;
    this.event.set(event);
    this.tab.set(tab);
    this.sheet.set(true);
  }

  offers(tab: string): boolean {
    return this.tabs().some((t) => t.id === tab);
  }

  // I campi di una scheda: ripartono dalla bozza e la tengono aggiornata. Da chiamare dove si può usare inject()
  form<T extends object>(tab: string, empty: T): WritableSignal<T> {
    const key = this.key;
    const form = signal<T>({ ...empty, ...readDraft(key)[tab] });
    const untouched = JSON.stringify(empty);
    effect(() => keepDraft(key, tab, JSON.stringify(form()) === untouched ? null : form()));
    return form;
  }

  // Manda quello che si è scritto, poi chiude. Finisce anche se intanto si apre un altro record, che ha la sua bozza
  send(tab: string, request: Observable<unknown>, message: TranslationKey): void {
    if (this.saving()) return;
    const key = this.key;
    this.saving.set(true);
    request.subscribe({
      next: () => {
        if (key === this.key) this.discard(tab);
        else keepDraft(key, tab, null);
        this.activities.touch();
        this.toasts.success(this.i18n.t(message));
      },
      // il messaggio l'ha già dato errorToastInterceptor, e quello che si è scritto resta
      error: () => {
        if (key === this.key) this.saving.set(false);
      }
    });
  }

  discard(tab: string): void {
    keepDraft(this.key, tab, null);
    this.tab.set(null);
    this.sheet.set(false);
    this.event.set(null);
    this.saving.set(false);
  }
}
