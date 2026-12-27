import { Component, computed, DestroyRef, inject, input, model, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';

import { readStoredFile, storedFile } from '../../core/stored-file';
import { FileService } from '../../services/file.service';
import { I18nService } from '../../services/i18n';

// Campo FILE o IMAGE: il file si carica subito, nel record finisce il suo indirizzo
@Component({
  selector: 'app-file-input',
  template: `
    @if (value(); as v) {
      <div class="flex items-center gap-2 text-sm min-h-10">
        @if (file(); as f) {
          <a [href]="f.href" target="_blank" rel="noopener" class="link truncate">{{ f.name }}</a>
        } @else {
          <span class="truncate">{{ v }}</span>
        }
        <button type="button" class="btn btn-ghost btn-xs rounded-sm" (click)="value.set(null)">{{ i18n.t('common.remove') }}</button>
      </div>
    } @else {
      <input type="file" class="file-input rounded-sm w-full" [accept]="image() ? 'image/*' : ''" [disabled]="uploading()"
             [attr.aria-label]="label()" (change)="upload($event)" />
      @if (uploading()) {
        <p class="text-xs text-base-content/60 mt-1" role="status">{{ i18n.t('detail.uploading') }}</p>
      }
    }
  `
})
export class FileInput {
  protected readonly i18n = inject(I18nService);
  private readonly files = inject(FileService);
  private readonly destroyRef = inject(DestroyRef);

  readonly value = model<string | null>(null);
  readonly label = input.required<string>();
  readonly image = input(false);
  // null finché il record non esiste
  readonly recordId = input<string | null>(null);

  protected readonly uploading = signal(false);
  protected readonly file = computed(() => readStoredFile(this.value()));

  protected upload(event: Event): void {
    const file = (event.target as HTMLInputElement).files?.[0];
    if (!file) return;
    this.uploading.set(true);
    this.files
      .upload(file, this.recordId())
      .pipe(takeUntilDestroyed(this.destroyRef))
      .subscribe({
        next: (saved) => {
          this.uploading.set(false);
          this.value.set(storedFile(saved));
        },
        error: () => this.uploading.set(false)
      });
  }
}
