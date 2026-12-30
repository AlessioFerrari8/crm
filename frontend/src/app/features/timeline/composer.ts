import { NgComponentOutlet, NgTemplateOutlet } from '@angular/common';
import { Component, computed, effect, ElementRef, inject, input, signal, Type } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { ActivatedRoute, Router } from '@angular/router';
import { LucideAngularModule } from 'lucide-angular';

import { UiModal } from '../../components/ui/modal';
import { resolveObjectIcon } from '../../core/object-icons';
import { RecordContext } from '../../core/record-context';
import { smallScreen } from '../../core/viewport';
import { I18nService } from '../../services/i18n';
import { ComposerState } from './composer-state';
import { ComposerForm } from './composer-tabs';

// Le cose che si possono scrivere su un record, una scheda ciascuna. Chiuso è una riga di pulsanti; sul telefono un pulsante
// solo, che apre un foglio
@Component({
  selector: 'app-composer',
  imports: [NgComponentOutlet, NgTemplateOutlet, LucideAngularModule, UiModal],
  templateUrl: './composer.html',
  host: { class: 'block', '(keydown)': 'onKeydown($event)' }
})
export class Composer {
  protected readonly i18n = inject(I18nService);
  protected readonly state = inject(ComposerState);
  protected readonly iconFor = resolveObjectIcon;
  protected readonly small = smallScreen();
  private readonly host = inject<ElementRef<HTMLElement>>(ElementRef).nativeElement;

  readonly ctx = input.required<RecordContext>();

  protected readonly active = computed(() => this.state.tabs().find((t) => t.id === this.state.tab()) ?? null);
  protected readonly form = signal<Type<ComposerForm> | null>(null);
  protected readonly inputs = computed(() => ({ ctx: this.ctx() }));

  constructor() {
    this.state.start();
    this.openAsked();
    effect(() => {
      const tab = this.active();
      if (!tab) this.form.set(null);
      // la scheda di prima resta finché non arriva la nuova: la pagina non salta
      void tab?.load().then((form) => {
        if (this.active() !== tab) return;
        this.form.set(form);
        if (this.state.focus) setTimeout(() => this.host.querySelector<HTMLElement>('[data-first]')?.focus());
      });
    });
  }

  // `?log=call` e `?log=meeting&event=<id>`: chi arriva da Oggi trova la scheda già aperta. Poi spariscono dall'indirizzo:
  // ricaricando la pagina, o tornando indietro, non si riapre
  private openAsked(): void {
    const route = inject(ActivatedRoute);
    const router = inject(Router);
    const id = inject(RecordContext).recordId();
    route.queryParamMap.pipe(takeUntilDestroyed()).subscribe((params) => {
      const tab = params.get('log');
      // passando a un altro record i parametri arrivano mentre c'è ancora questo
      if (!tab || route.snapshot.paramMap.get('id') !== id) return;
      this.state.show(tab, params.get('event'));
      void router.navigate([], { relativeTo: route, queryParams: { log: null, event: null }, queryParamsHandling: 'merge', replaceUrl: true });
    });
  }

  // Ctrl+Invio salva da qualunque campo
  protected onKeydown(event: KeyboardEvent): void {
    if (event.key !== 'Enter' || !(event.ctrlKey || event.metaKey)) return;
    event.preventDefault();
    this.host.querySelector('form')?.requestSubmit();
  }
}
