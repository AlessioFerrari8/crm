import { Component, computed, DestroyRef, inject, Service, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';

import { PermissionService } from '../../core/permissions';
import { I18nService } from '../../services/i18n';
import { ToastService } from '../../services/toast.service';
import { ActivitiesService, ActivityDto } from './activities.service';

export type CallChannel = 'phone' | 'whatsapp';
export type CallOutcome = 'answered' | 'no_answer' | 'call_back';

export interface PendingCall {
  recordId: string;
  name: string | null;
  channel: CallChannel;
  // quando si è toccato il numero: è l'ora dell'attività, non quella della risposta
  at: number;
}

// Ricorda la chiamata o il messaggio appena aperti da una scheda. Quando si torna alla pagina (visibilitychange) la
// barra chiede com'è andata: il programma non lo sa, lo dice chi ha chiamato. Una sola in attesa per volta.
@Service()
export class CallReturnService {
  private readonly permissions = inject(PermissionService);
  private readonly pending = signal<PendingCall | null>(null);
  private readonly asked = signal<PendingCall | null>(null);
  private away = false;

  // senza modulo telefono o senza permesso di scrivere attività la domanda non c'è
  readonly visible = computed(() => (this.canAsk() ? this.asked() : null));

  constructor() {
    document.addEventListener('visibilitychange', this.onVisibility);
    inject(DestroyRef).onDestroy(() => document.removeEventListener('visibilitychange', this.onVisibility));
  }

  private readonly onVisibility = (): void => {
    if (document.visibilityState === 'hidden') {
      this.away = this.pending() !== null;
    } else if (this.away && this.pending()) {
      this.away = false;
      if (this.canAsk()) this.asked.set(this.pending());
    }
  };

  canAsk(): boolean {
    return this.permissions.moduleOn('channel_phone') && this.permissions.can('activity', 'write');
  }

  // su una scheda (recordId presente) e solo se poi si potrà registrare l'esito
  arm(recordId: string | null | undefined, name: string | null | undefined, channel: CallChannel): void {
    if (!recordId || !this.canAsk()) return;
    this.away = false;
    this.asked.set(null);
    this.pending.set({ recordId, name: name ?? null, channel, at: Date.now() });
  }

  ignore(): void {
    this.away = false;
    this.pending.set(null);
    this.asked.set(null);
  }

  done(): void {
    this.ignore();
  }
}

// La barra in fondo alla pagina, montata nel root: resta cambiando pagina e si chiude con Esc o Ignora
@Component({
  selector: 'app-call-return',
  templateUrl: './call-return.html',
  host: { '(document:keydown.escape)': 'onEscape($event)' }
})
export class CallReturnBar {
  protected readonly i18n = inject(I18nService);
  protected readonly calls = inject(CallReturnService);
  private readonly activities = inject(ActivitiesService);
  private readonly toasts = inject(ToastService);
  private readonly destroyRef = inject(DestroyRef);

  protected readonly call = this.calls.visible;
  protected readonly note = signal('');
  protected readonly saving = signal(false);

  protected readonly question = computed(() => {
    const call = this.call();
    if (!call) return '';
    const name = call.name?.trim();
    return name ? this.i18n.t('phone.returnQuestion', { name }) : this.i18n.t('phone.returnQuestionGeneric');
  });

  protected onEscape(event: Event): void {
    const e = event as KeyboardEvent;
    if (e.defaultPrevented || !this.call()) return;
    e.preventDefault();
    this.ignore();
  }

  protected save(outcome: CallOutcome): void {
    const call = this.call();
    if (!call || this.saving()) return;
    const note = this.note().trim();
    const dto: ActivityDto = {
      kind: call.channel === 'whatsapp' ? 'chat' : 'call',
      channel: call.channel,
      direction: 'out',
      outcome,
      recordIds: [call.recordId],
      occurredAt: new Date(call.at).toISOString()
    };
    if (note) dto.body = note;
    this.saving.set(true);
    this.activities
      .create(dto)
      .pipe(takeUntilDestroyed(this.destroyRef))
      .subscribe({
        next: () => {
          this.saving.set(false);
          this.note.set('');
          this.calls.done();
          this.toasts.success(this.i18n.t('phone.saved'));
        },
        // il messaggio lo dà errorToastInterceptor; la barra resta per riprovare
        error: () => this.saving.set(false)
      });
  }

  protected ignore(): void {
    if (this.saving()) return;
    this.note.set('');
    this.calls.ignore();
  }
}
