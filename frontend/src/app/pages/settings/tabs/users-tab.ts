import { Component, DestroyRef, computed, inject, signal } from '@angular/core';
import { takeUntilDestroyed, toSignal } from '@angular/core/rxjs-interop';
import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { Subject, catchError, of, startWith, switchMap, tap } from 'rxjs';

import { UiButton } from '../../../components/ui/button';
import { UiDialog } from '../../../components/ui/dialog';
import { UiPasswordRules, passwordValid } from '../../../components/ui/password-rules';
import { UiSpinner } from '../../../components/ui/spinner';
import { UserSummary } from '../../../models/admin';
import { AdminService } from '../../../services/admin.service';
import { ConfirmService } from '../../../services/confirm.service';
import { I18nService } from '../../../services/i18n';
import { injectRoleChoices } from './role-choices';

@Component({
  selector: 'app-users-tab',
  standalone: true,
  imports: [ReactiveFormsModule, UiButton, UiDialog, UiSpinner, UiPasswordRules],
  templateUrl: './users-tab.html'
})
export class UsersTab {
  protected readonly i18n = inject(I18nService);
  private readonly fb = inject(FormBuilder);
  private readonly admin = inject(AdminService);
  private readonly confirmService = inject(ConfirmService);
  private readonly destroyRef = inject(DestroyRef);

  protected readonly roles = injectRoleChoices();
  protected readonly loading = signal(true);
  protected readonly submitting = signal(false);
  protected readonly error = signal<string | null>(null);
  // token mostrato una sola volta dopo l'invito (il backend non manda email in questo porting)
  protected readonly inviteToken = signal<string | null>(null);
  protected readonly copied = signal(false);

  // link completo alla pagina di accettazione (/invite), da passare all'invitato
  protected inviteLink(token: string): string {
    return `${location.origin}/invite?token=${token}`;
  }

  protected copyInviteLink(token: string): void {
    navigator.clipboard.writeText(this.inviteLink(token)).then(() => {
      this.copied.set(true);
      setTimeout(() => this.copied.set(false), 2000);
    });
  }

  private readonly reload$ = new Subject<void>();

  protected readonly users = toSignal(
    this.reload$.pipe(
      startWith(undefined),
      tap(() => this.loading.set(true)),
      switchMap(() => this.admin.listUsers().pipe(catchError(() => of<UserSummary[]>([])))),
      tap(() => this.loading.set(false))
    ),
    { initialValue: [] as UserSummary[] }
  );

  protected readonly form = this.fb.nonNullable.group({
    email: ['', [Validators.required, Validators.email]],
    roleKey: ['agent', Validators.required]
  });

  protected invite(): void {
    if (this.form.invalid || this.submitting()) {
      this.form.markAllAsTouched();
      return;
    }
    this.submitting.set(true);
    this.error.set(null);
    const { email, roleKey } = this.form.getRawValue();
    this.admin
      .invite(email, roleKey)
      .pipe(takeUntilDestroyed(this.destroyRef))
      .subscribe({
        next: (res) => {
          this.submitting.set(false);
          this.inviteToken.set(res.inviteToken);
          this.form.reset({ roleKey: 'agent' });
          this.reload$.next();
        },
        error: (err) => {
          this.submitting.set(false);
          this.error.set(err?.error?.message ?? this.i18n.t('users.inviteFailed'));
        }
      });
  }

  protected deactivate(user: UserSummary): void {
    this.confirmService.ask(this.i18n.t('users.confirmDeactivate', { email: user.email })).then((ok) => {
      if (!ok) return;
      this.admin
        .deactivateUser(user.id)
        .pipe(takeUntilDestroyed(this.destroyRef))
        .subscribe(() => this.reload$.next());
    });
  }

  // feedback "password aggiornata" sull'utente appena resettato
  protected readonly resetDoneId = signal<string | null>(null);

  // modal di reset con checklist dei requisiti (stessa PasswordPolicy del backend)
  protected readonly resetTarget = signal<UserSummary | null>(null);
  protected readonly resetPw = signal('');
  protected readonly resetSubmitting = signal(false);
  protected readonly resetPwOk = computed(() => passwordValid(this.resetPw()));

  protected openReset(user: UserSummary): void {
    this.resetPw.set('');
    this.resetTarget.set(user);
  }

  protected confirmReset(): void {
    const user = this.resetTarget();
    if (!user || !this.resetPwOk() || this.resetSubmitting()) return;
    this.resetSubmitting.set(true);
    this.admin
      .resetPassword(user.id, this.resetPw())
      .pipe(takeUntilDestroyed(this.destroyRef))
      .subscribe({
        next: () => {
          this.resetSubmitting.set(false);
          this.resetTarget.set(null);
          this.resetDoneId.set(user.id);
          setTimeout(() => this.resetDoneId.set(null), 2500);
        },
        error: (err) => {
          this.resetSubmitting.set(false);
          this.error.set(err?.error?.message ?? this.i18n.t('users.resetFailed'));
        }
      });
  }
}
