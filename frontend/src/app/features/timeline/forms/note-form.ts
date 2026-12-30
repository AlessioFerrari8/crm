import { Component, inject, input } from '@angular/core';

import { RecordContext } from '../../../core/record-context';
import { I18nService } from '../../../services/i18n';
import { RecordsService } from '../../../services/records.service';
import { ComposerFooter } from '../composer-footer';
import { ComposerState } from '../composer-state';
import { ComposerForm } from '../composer-tabs';

@Component({
  selector: 'app-note-form',
  imports: [ComposerFooter],
  templateUrl: './note-form.html'
})
export class NoteForm implements ComposerForm {
  protected readonly i18n = inject(I18nService);
  private readonly records = inject(RecordsService);
  private readonly composer = inject(ComposerState);

  readonly ctx = input.required<RecordContext>();
  protected readonly form = this.composer.form('note', { text: '', forCustomer: false });

  protected set(part: Partial<{ text: string; forCustomer: boolean }>): void {
    this.form.update((f) => ({ ...f, ...part }));
  }

  protected save(): void {
    const { text, forCustomer } = this.form();
    if (text.trim()) this.composer.send('note', this.records.addNote(this.ctx().recordId(), text.trim(), forCustomer), 'timeline.note.saved');
  }
}
