import { Component, inject, input, OnInit, output, signal } from '@angular/core';
import { Observable } from 'rxjs';

import { UiButton } from '../../components/ui/button';
import { I18nService } from '../../services/i18n';
import { RecordsService } from '../../services/records.service';
import { ActivitiesService } from './activities.service';
import { ActivityDto, Outcome, TimelineItem } from './timeline.models';

export const CALL_OUTCOMES = ['answered', 'no_answer', 'call_back'] as const satisfies Outcome[];

interface Edit {
  text: string;
  forCustomer: boolean;
  outcome: Outcome | null;
  minutes: string;
}

// solo quello che è cambiato: un testo vuoto e zero minuti cancellano
export function activityChanges(item: TimelineItem, before: string, edit: Edit): ActivityDto {
  const minutes = Number(edit.minutes) || 0;
  return {
    ...(edit.text.trim() !== before.trim() ? { body: edit.text.trim() } : {}),
    ...(edit.outcome && edit.outcome !== item.outcome ? { outcome: edit.outcome } : {}),
    ...(minutes !== (item.durationMin ?? 0) ? { durationMin: minutes } : {})
  };
}

// Corregge al suo posto una nota o un'attività già scritta
@Component({
  selector: 'app-entry-edit',
  imports: [UiButton],
  templateUrl: './entry-edit.html',
  host: { class: 'block', '(keydown.escape)': 'closed.emit()', '(keydown.control.enter)': 'save()', '(keydown.meta.enter)': 'save()' }
})
export class EntryEdit implements OnInit {
  protected readonly i18n = inject(I18nService);
  private readonly records = inject(RecordsService);
  private readonly activities = inject(ActivitiesService);
  protected readonly outcomes = CALL_OUTCOMES;

  readonly item = input.required<TimelineItem>();
  // il record della nota, che può essere uno collegato
  readonly recordId = input.required<string>();
  readonly closed = output<void>();

  protected readonly form = signal<Edit | null>(null);
  protected readonly saving = signal(false);
  private before = '';

  ngOnInit(): void {
    const { id, text, data } = this.item();
    if (!data.truncated) return this.fill(text ?? '');
    this.activities.get(id).subscribe({ next: (a) => this.fill(a.body ?? ''), error: () => this.closed.emit() });
  }

  protected set(part: Partial<Edit>): void {
    this.form.update((f) => f && { ...f, ...part });
  }

  protected canSave(): boolean {
    // una nota vuota si elimina, non si salva
    return this.item().kind !== 'note' || !!this.form()?.text.trim();
  }

  protected save(): void {
    const form = this.form();
    if (!form || this.saving() || !this.canSave()) return;
    this.saving.set(true);
    const item = this.item();
    const request: Observable<unknown> =
      item.kind === 'note'
        ? this.records.updateNote(this.recordId(), item.id, { body: form.text.trim(), customerVisible: form.forCustomer })
        : this.activities.update(item.id, activityChanges(item, this.before, form));
    request.subscribe({
      next: () => {
        if (item.kind === 'note') this.activities.touch();
        this.closed.emit();
      },
      // il messaggio l'ha già dato errorToastInterceptor
      error: () => this.saving.set(false)
    });
  }

  private fill(text: string): void {
    const { data, outcome, durationMin } = this.item();
    this.before = text;
    this.form.set({ text, forCustomer: !!data.customerVisible, outcome, minutes: String(durationMin ?? '') });
  }
}
