import { Component, DestroyRef, inject, signal, WritableSignal } from '@angular/core';
import { takeUntilDestroyed, toSignal } from '@angular/core/rxjs-interop';
import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { Router, RouterLink } from '@angular/router';

import { UiButton } from '../../components/ui/button';
import { UiCard } from '../../components/ui/card';
import { UiLabel } from '../../components/ui/label';
import { AppLogo } from '../../components/ui/logo';
import { AuthService } from '../../services/auth.service';
import { I18nService } from '../../services/i18n';
import { catchError, of } from 'rxjs';

import { isStartingUp } from '../../core/starting-up.interceptor';

@Component({
  selector: 'app-login',
  standalone: true,
  imports: [ReactiveFormsModule, RouterLink, UiButton, UiCard, UiLabel, AppLogo],
  templateUrl: './login.html'
})
export class Login {
  private readonly fb = inject(FormBuilder);
  private readonly auth = inject(AuthService);
  private readonly router = inject(Router);
  private readonly destroyRef = inject(DestroyRef);
  protected readonly i18n = inject(I18nService);

  protected readonly submitting = signal(false);
  protected readonly error = signal<string | null>(null);


  // secondo passo: password già accettata, si chiede il codice dell'app, oppure uno di recupero
  protected readonly mfaStep: WritableSignal<boolean> = signal(false);
  protected readonly useRecovery: WritableSignal<boolean> = signal(false);
  protected readonly code = signal('');

  // true dopo un 403 EMAIL_NOT_VERIFIED: compare "Rinvia email"
  protected readonly notVerified: WritableSignal<boolean> = signal(false);
  protected readonly resendMsg: WritableSignal<string | null> = signal(null);

  // decide quale link mostrare in fondo: undefined = in caricamento, null = backend non raggiungibile
  protected readonly status = toSignal(this.auth.status().pipe(catchError(() => of(null))), {
    initialValue: undefined
  });

  protected readonly form = this.fb.nonNullable.group({
    email: ['', [Validators.required, Validators.email]],
    password: ['', [Validators.required]]
  });

  protected submit(): void {
    if (this.form.invalid || this.submitting()) {
      this.form.markAllAsTouched();
      return;
    }
    this.submitting.set(true);
    this.error.set(null);
    this.notVerified.set(false);
    this.resendMsg.set(null);
    const { email, password } = this.form.getRawValue();
    this.auth
      .login(email, password)
      .pipe(takeUntilDestroyed(this.destroyRef))
      .subscribe({
        next: (r) => {
          this.submitting.set(false);
          if (r === 'mfa') {
            this.mfaStep.set(true);
            return;
          }
          this.router.navigate(['/']);
        },
        error: (err) => {
          this.submitting.set(false);
          // il server si sta avviando: lo dice già la riga in alto
          if (isStartingUp(err)) return;
          // password giusta ma email NON CONFERMATA: il backend lo dice solo in questo caso
          if (err?.status === 403 && err?.error?.code === 'EMAIL_NOT_VERIFIED') {
            this.notVerified.set(true);
            this.error.set(this.i18n.t('login.notVerified'))
            return;
          }
          this.error.set(this.i18n.t('login.badCredentials'));
        }
      });
  }

  protected verify(): void {
    const value = this.code().trim();
    if (!value || this.submitting()) return;
    this.submitting.set(true);
    this.error.set(null);
    const call = this.useRecovery()
      ? this.auth.verifyMfa(null, value)
      : this.auth.verifyMfa(value);

    call.pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: () => {
        this.submitting.set(false);
        this.router.navigate(['/']);
      },
      error: (err) => {
        this.submitting.set(false);
        if (isStartingUp(err)) return;
        // 401 col token di sfida scaduto (5 min): si ricomincia dalla password
        if (err?.status === 401 && !this.auth.mfaToken()) this.mfaStep.set(false);
        this.error.set(this.i18n.t('login.badCode'));
        this.code.set('');
      }
    });
  }

  protected resend(): void {
    const email = this.form.controls.email.value.trim();
    if (!email) return;
    this.auth
      .resendVerification(email)
      .pipe(takeUntilDestroyed(this.destroyRef))
      .subscribe({
        next: () => this.resendMsg.set(this.i18n.t('login.resendSent')),
        error: () => this.resendMsg.set(this.i18n.t('auth.tooMany'))
      });
  }

}
