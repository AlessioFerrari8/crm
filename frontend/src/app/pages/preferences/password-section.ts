import { Component, computed, DestroyRef, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';

import { UiButton } from '../../components/ui/button';
import { UiPasswordRules, passwordValid } from '../../components/ui/password-rules';
import { errorKey } from '../../core/error-message';
import { AuthService } from '../../services/auth.service';
import { I18nService } from '../../services/i18n';

@Component({
  selector: 'app-password-section',
  imports: [UiButton, UiPasswordRules],
  templateUrl: './password-section.html'
})
export class PasswordSection {
  protected readonly i18n = inject(I18nService);
  private readonly auth = inject(AuthService);
  private readonly destroyRef = inject(DestroyRef);

  protected readonly current = signal('');
  protected readonly next = signal('');
  protected readonly confirm = signal('');
  protected readonly submitting = signal(false);
  protected readonly error = signal<string | null>(null);
  protected readonly done = signal(false);
  protected readonly ready = computed(() => this.current().length > 0 && passwordValid(this.next()));

  protected submit(event: Event): void {
    event.preventDefault();
    if (!this.ready() || this.submitting()) return;
    if (this.next() !== this.confirm()) {
      this.error.set(this.i18n.t('topbar.pwMismatch'));
      return;
    }
    this.submitting.set(true);
    this.error.set(null);
    this.done.set(false);
    this.auth
      .changePassword(this.current(), this.next())
      .pipe(takeUntilDestroyed(this.destroyRef))
      .subscribe({
        next: () => {
          this.submitting.set(false);
          this.done.set(true);
          for (const field of [this.current, this.next, this.confirm]) field.set('');
        },
        error: (err) => {
          this.submitting.set(false);
          // /api/auth/* è escluso da errorToastInterceptor: traduzione per codice qui
          const key = errorKey(err);
          this.error.set(key ? this.i18n.t(key) : (err?.error?.message ?? this.i18n.t('topbar.pwChangeFailed')));
        }
      });
  }
}
