import { Component, computed, ElementRef, inject, input, signal } from '@angular/core';
import { concat, tap, toArray } from 'rxjs';

import { RecordContext } from '../../../core/record-context';
import { I18nService } from '../../../services/i18n';
import { ActivitiesService } from '../activities.service';
import { aboutOf, messageActivity, MessageForm as Fields, pastedActivity } from '../composer-dto';
import { ComposerFooter } from '../composer-footer';
import { ComposerState } from '../composer-state';
import { ComposerForm } from '../composer-tabs';
import { dayWords, parseAt } from '../timeline-view';
import { Channel, Direction } from '../timeline.models';
import { parseWhatsapp, PastedDay } from '../whatsapp-paste';
import { peopleOf } from './people';
import { PersonField } from './person-field';
import { WhenField } from './when-field';

// Un messaggio scritto a mano, o una conversazione incollata: quella si divide per giorno e si guarda prima di salvarla
@Component({
  selector: 'app-message-form',
  imports: [ComposerFooter, PersonField, WhenField],
  templateUrl: './message-form.html'
})
export class MessageForm implements ComposerForm {
  protected readonly i18n = inject(I18nService);
  private readonly activities = inject(ActivitiesService);
  private readonly composer = inject(ComposerState);
  private readonly host = inject<ElementRef<HTMLElement>>(ElementRef).nativeElement;
  protected readonly channels: Channel[] = ['whatsapp', 'sms', 'telegram', 'other'];
  protected readonly directions: Direction[] = ['in', 'out'];

  readonly ctx = input.required<RecordContext>();
  protected readonly form = this.composer.form<Fields>('message', { who: null, channel: 'whatsapp', direction: 'in', text: '', when: '' });
  protected readonly people = peopleOf(this.ctx);
  protected readonly person = computed(() => this.form().who ?? this.people.usual());

  // i giorni della conversazione incollata; null: si scrive a mano
  protected readonly days = signal<PastedDay[] | null>(null);
  protected readonly skipped = signal<string[]>([]);
  protected readonly chosen = computed(() => (this.days() ?? []).filter((d) => !this.skipped().includes(d.day)));
  protected readonly byHand = signal(false);

  protected set(part: Partial<Fields>): void {
    this.form.update((f) => ({ ...f, ...part }));
  }

  protected dayOf(d: PastedDay): string {
    return dayWords(parseAt(d.day), new Date());
  }

  protected skip(day: string, out: boolean): void {
    this.skipped.update((list) => (out ? [...list, day] : list.filter((d) => d !== day)));
  }

  // dove il browser non lascia leggere gli appunti, o non c'è una conversazione, si incolla a mano nel campo
  protected async paste(): Promise<void> {
    const text = (await navigator.clipboard?.readText?.().catch(() => '')) ?? '';
    if (this.read(text)) return;
    this.byHand.set(true);
    this.host.querySelector('textarea')?.focus();
  }

  protected onPaste(event: ClipboardEvent): void {
    if (this.read(event.clipboardData?.getData('text/plain') ?? '')) event.preventDefault();
  }

  protected save(): void {
    const about = aboutOf(this.ctx());
    if (this.days()) {
      if (this.chosen().length === 0) return;
      // uno alla volta: se uno non riesce restano da salvare solo quelli che mancano
      const saves = this.chosen().map((day) =>
        this.activities.create(pastedActivity(day, about, this.person())).pipe(tap(() => this.days.update((list) => list!.filter((d) => d !== day))))
      );
      this.composer.send('message', concat(...saves).pipe(toArray()), 'timeline.paste.saved');
    } else if (this.form().text.trim()) {
      this.composer.send('message', this.activities.create(messageActivity(this.form(), about, this.person())), 'timeline.message.saved');
    }
  }

  private read(text: string): boolean {
    const days = parseWhatsapp(text);
    if (days.length === 0) return false;
    this.skipped.set([]);
    this.byHand.set(false);
    this.days.set(days);
    return true;
  }
}
