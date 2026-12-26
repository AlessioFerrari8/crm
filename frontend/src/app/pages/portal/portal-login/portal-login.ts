import { Component, inject, signal, WritableSignal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { ActivatedRoute, Router } from '@angular/router';
import { PortalService } from '../../../services/portal.service';
import { I18nService } from '../../../services/i18n';



// login e accettazione dell'invito nella stessa pagina: /portal/login e /portal/invite?token=...
@Component({
  selector: 'app-portal-login',
  imports: [FormsModule],
  templateUrl: './portal-login.html',
  styles: ``,
})
export class PortalLogin {
  protected readonly i18n = inject(I18nService);

  private readonly portal = inject(PortalService);
  private readonly router = inject(Router);
  protected readonly token = inject(ActivatedRoute).snapshot.queryParamMap.get('token');

  protected email = '';
  protected password = '';
  protected readonly busy: WritableSignal<boolean> = signal(false);
  protected readonly error: WritableSignal<string | null> = signal(null);
  protected readonly info: WritableSignal<string | null> = signal(null);

  protected submit(): void {
    this.busy.set(true);
    this.error.set(null);
    if (this.token) {
      this.portal.acceptInvite(this.token, this.password).subscribe({
        next: () => {
          this.busy.set(false);
          this.info.set(this.i18n.t('portal.passwordSaved'));
          this.router.navigate(['/portal/login']);
        },
        error: (e) => {
          this.busy.set(false);
          this.error.set(e?.error?.message ?? this.i18n.t('invite.invalid'));
        }
      });
      return;
    }
    this.portal.login(this.email, this.password).subscribe({
      next: () => this.router.navigate(['/portal']),
      error: () => {
        this.busy.set(false);
        this.error.set(this.i18n.t('login.badCredentials'));
      }
    });
  }

}
