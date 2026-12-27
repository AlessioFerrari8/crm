import { Component, DestroyRef, inject, input, signal, WritableSignal } from '@angular/core';
import { takeUntilDestroyed, toObservable, toSignal } from '@angular/core/rxjs-interop';
import { catchError, of, startWith, Subject, switchMap } from 'rxjs';

import { RecordContext } from '../../../core/record-context';
import { RecordNote } from '../../../models/record';
import { AuthService } from '../../../services/auth.service';
import { ConfirmService } from '../../../services/confirm.service';
import { currentLocale, I18nService } from '../../../services/i18n';
import { RecordsService } from '../../../services/records.service';

@Component({
  selector: 'app-notes-block',
  templateUrl: './notes-block.html',
  host: { class: 'block' }
})
export class NotesBlock {
  protected readonly i18n = inject(I18nService);
  private readonly recordsService = inject(RecordsService);
  private readonly auth = inject(AuthService);
  private readonly confirmService = inject(ConfirmService);
  private readonly destroyRef = inject(DestroyRef);

  readonly ctx = input.required<RecordContext>();

  private readonly reload$ = new Subject<void>();
  protected readonly noteBody = signal('');
  protected readonly noteForCustomer: WritableSignal<boolean> = signal(false);
  protected readonly noteSaving: WritableSignal<boolean> = signal(false);

  protected readonly notes = toSignal(
    toObservable(this.ctx).pipe(
      switchMap((ctx) =>
        this.reload$.pipe(
          startWith(undefined),
          switchMap(() => this.recordsService.listNotes(ctx.recordId()).pipe(catchError(() => of<RecordNote[]>([]))))
        )
      )
    ),
    { initialValue: [] as RecordNote[] }
  );

  protected addNote(): void {
    const body = this.noteBody().trim();
    if (!body || this.noteSaving()) return;
    this.noteSaving.set(true);
    this.recordsService
      .addNote(this.ctx().recordId(), body, this.noteForCustomer())
      .pipe(takeUntilDestroyed(this.destroyRef))
      .subscribe({
        next: () => {
          this.noteSaving.set(false);
          this.noteBody.set('');
          this.noteForCustomer.set(false);
          this.reload$.next();
        },
        error: () => this.noteSaving.set(false)
      });
  }

  // solo l'autore vede il cestino (il backend rifiuta comunque le note altrui)
  protected isMyNote(n: RecordNote): boolean {
    return n.authorId != null && n.authorId === this.auth.user()?.userId;
  }

  protected deleteNote(n: RecordNote): void {
    this.confirmService.ask(this.i18n.t('detail.confirm.deleteNote')).then((ok) => {
      if (!ok) return;
      this.recordsService
        .removeNote(this.ctx().recordId(), n.id)
        .pipe(takeUntilDestroyed(this.destroyRef))
        .subscribe(() => this.reload$.next());
    });
  }

  protected noteDate(n: RecordNote): string {
    return new Date(n.createdAt).toLocaleString(currentLocale());
  }
}
