import { NgComponentOutlet, NgTemplateOutlet } from '@angular/common';
import { Component, computed, effect, ElementRef, inject, input, signal, Type } from '@angular/core';
import { LucideAngularModule } from 'lucide-angular';

import { UiModal } from '../../components/ui/modal';
import { resolveObjectIcon } from '../../core/object-icons';
import { RecordContext } from '../../core/record-context';
import { smallScreen } from '../../core/viewport';
import { I18nService } from '../../services/i18n';
import { ComposerState } from './composer-state';
import { COMPOSER_TABS, ComposerForm } from './composer-tabs';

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

  protected readonly tabs = computed(() => COMPOSER_TABS.filter((t) => t.when(this.ctx())));
  protected readonly active = computed(() => this.tabs().find((t) => t.id === this.state.tab()) ?? null);
  protected readonly form = signal<Type<ComposerForm> | null>(null);
  protected readonly inputs = computed(() => ({ ctx: this.ctx() }));

  constructor() {
    this.state.start();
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

  // Ctrl+Invio salva da qualunque campo
  protected onKeydown(event: KeyboardEvent): void {
    if (event.key !== 'Enter' || !(event.ctrlKey || event.metaKey)) return;
    event.preventDefault();
    this.host.querySelector('form')?.requestSubmit();
  }
}
