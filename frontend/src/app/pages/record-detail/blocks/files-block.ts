import { Component, DestroyRef, inject, input, signal, WritableSignal } from '@angular/core';
import { takeUntilDestroyed, toObservable, toSignal } from '@angular/core/rxjs-interop';
import { catchError, of, startWith, Subject, switchMap } from 'rxjs';

import { RecordContext } from '../../../core/record-context';
import { ActivitiesService } from '../../../features/timeline/activities.service';
import { FileObject } from '../../../models/file-object';
import { FileService } from '../../../services/file.service';
import { I18nService } from '../../../services/i18n';

@Component({
  selector: 'app-files-block',
  templateUrl: './files-block.html',
  host: { class: 'block' }
})
export class FilesBlock {
  protected readonly i18n = inject(I18nService);
  private readonly fileService = inject(FileService);
  private readonly activities = inject(ActivitiesService);
  private readonly destroyRef = inject(DestroyRef);

  readonly ctx = input.required<RecordContext>();

  private readonly reload$ = new Subject<void>();
  protected readonly uploading: WritableSignal<boolean> = signal(false);

  protected readonly files = toSignal(
    toObservable(this.ctx).pipe(
      switchMap((ctx) =>
        this.reload$.pipe(
          startWith(undefined),
          switchMap(() => this.fileService.list(ctx.recordId()).pipe(catchError(() => of<FileObject[]>([]))))
        )
      )
    ),
    { initialValue: [] as FileObject[] }
  );

  protected downloadUrl(file: FileObject): string {
    return this.fileService.downloadUrl(file.id);
  }

  protected readonly sharing = signal<string | null>(null);

  // il cliente vede nella sua area solo i file segnati qui
  protected share(file: FileObject, box: HTMLInputElement): void {
    this.sharing.set(file.id);
    this.fileService
      .setCustomerVisible(file.id, box.checked)
      .pipe(takeUntilDestroyed(this.destroyRef))
      .subscribe({
        next: () => {
          this.sharing.set(null);
          this.reload$.next();
          this.activities.touch();
        },
        error: () => {
          this.sharing.set(null);
          box.checked = !box.checked;
        }
      });
  }

  protected onFileSelected(event: Event): void {
    const field = event.target as HTMLInputElement;
    const file = field.files?.[0];
    if (!file) return;
    this.uploading.set(true);
    this.fileService
      .upload(file, this.ctx().recordId())
      .pipe(takeUntilDestroyed(this.destroyRef))
      .subscribe({
        next: () => {
          this.uploading.set(false);
          field.value = ''; // permette di ricaricare lo stesso file
          this.reload$.next();
          this.activities.touch();
        },
        error: () => {
          this.uploading.set(false);
          field.value = '';
        }
      });
  }
}
