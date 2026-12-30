import { afterRenderEffect, Component, computed, ElementRef, inject, input, signal, viewChild } from '@angular/core';
import { RouterLink } from '@angular/router';
import { LucideAngularModule } from 'lucide-angular';

import { labelOf } from '../../core/label';
import { resolveObjectIcon } from '../../core/object-icons';
import { RecordContext } from '../../core/record-context';
import { ConfirmService } from '../../services/confirm.service';
import { FileService } from '../../services/file.service';
import { I18nService } from '../../services/i18n';
import { ObjectTypeService } from '../../services/object-type.service';
import { RecordsService } from '../../services/records.service';
import { ActivitiesService } from './activities.service';
import { ComposerState } from './composer-state';
import { EntryEdit } from './entry-edit';
import { TimelineItem } from './timeline.models';
import { entryHead, isComing, timeOf } from './timeline-view';

// Una voce della cronologia: che cosa, quando, chi, e da quale record arriva. Chi l'ha scritta la corregge qui
@Component({
  selector: 'app-timeline-entry',
  imports: [RouterLink, LucideAngularModule, EntryEdit],
  templateUrl: './entry.html',
  host: { class: 'group flex gap-2.5 py-2.5' }
})
export class TimelineEntry {
  protected readonly i18n = inject(I18nService);
  protected readonly files = inject(FileService);
  private readonly records = inject(RecordsService);
  private readonly activities = inject(ActivitiesService);
  private readonly confirm = inject(ConfirmService);
  protected readonly composer = inject(ComposerState);
  private readonly types = inject(ObjectTypeService).objects;
  protected readonly iconFor = resolveObjectIcon;

  readonly item = input.required<TimelineItem>();
  readonly ctx = input.required<RecordContext>();

  protected readonly head = computed(() => entryHead(this.item(), this.types(), new Date()));
  // un file ha il suo nome nel link, e una modifica il suo nella parola
  protected readonly title = computed(() => (['file', 'change'].includes(this.item().kind) ? null : this.item().title));
  protected readonly time = computed(() => {
    const item = this.item();
    if (isComing(item, new Date())) return '';
    return item.data.allDay ? this.i18n.t('today.allDay') : timeOf(item.at);
  });
  protected readonly from = computed(() => {
    const { origin, id, kind } = this.item();
    // un documento o un evento dice già di sé
    if (!origin || origin.id === id) return null;
    const type = labelOf(this.types()?.find((t) => t.key === origin.objectKey));
    return { what: `${type} ${origin.title || this.i18n.t('common.untitled')}`.trim(), link: ['/o', origin.objectKey, origin.id], key: kind === 'change' ? 'timeline.on' : 'timeline.from' } as const;
  });
  protected readonly changedFields = computed(() => (this.item().data.changes ?? []).map((c) => c.field).join(', '));
  protected readonly editable = computed(() => {
    const { kind, data, origin } = this.item();
    return kind === 'note' ? !!data.mine && this.ctx().canWrite(origin?.objectKey) : !!data.canEdit;
  });

  // una riunione finita di cui nessuno ha scritto l'esito
  protected readonly unanswered = computed(() => this.item().kind === 'event' && this.item().status === 'ended' && this.composer.offers('meeting'));

  protected readonly editing = signal(false);
  protected readonly open = signal(false);
  // il testo intero, se la cronologia ne ha solo l'inizio
  private readonly whole = signal<string | null>(null);
  protected readonly text = computed(() => (this.open() ? this.whole() : null) ?? this.item().text);
  protected readonly clipped = signal(false);
  private readonly paragraph = viewChild<ElementRef<HTMLElement>>('paragraph');

  constructor() {
    afterRenderEffect({
      read: () => {
        this.text();
        const p = this.paragraph()?.nativeElement;
        if (p && !this.open()) this.clipped.set(p.scrollHeight > p.clientHeight + 1);
      }
    });
  }

  protected toggle(): void {
    const { id, data } = this.item();
    this.open.update((open) => !open);
    if (this.open() && data.truncated && this.whole() === null) {
      this.activities.get(id).subscribe({ next: (a) => this.whole.set(a.body), error: () => undefined });
    }
  }

  protected remove(): void {
    const { id, kind, data } = this.item();
    const note = kind === 'note';
    void this.confirm.ask(this.i18n.t(note ? 'timeline.deleteNote' : 'timeline.deleteActivity')).then((ok) => {
      if (!ok) return;
      // il messaggio di un rifiuto lo dà errorToastInterceptor
      if (note) this.records.removeNote(data.recordId ?? this.ctx().recordId(), id).subscribe({ next: () => this.activities.touch(), error: () => undefined });
      else this.activities.remove(id).subscribe({ error: () => undefined });
    });
  }
}
