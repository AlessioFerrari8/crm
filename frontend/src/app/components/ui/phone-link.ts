import { Component, computed, inject, input } from '@angular/core';

import { telHref, whatsappHref } from '../../core/phone-number';
import { PermissionService } from '../../core/permissions';
import { CallReturnService } from '../../features/timeline/call-return';
import { I18nService } from '../../services/i18n';
import { ToastService } from '../../services/toast.service';
import { MenuItem, UiMenu } from './menu';

// Numero di telefono da toccare, con accanto le altre cose che si possono fare con quel numero. Chiama e WhatsApp
// spariscono se il canale è spento, Copia resta; i link veri li apre il browser (tel: e nuova scheda con noopener).
@Component({
  selector: 'ui-phone-link',
  imports: [UiMenu],
  templateUrl: './phone-link.html',
  host: { class: 'inline-flex items-center gap-1 min-w-0 max-w-full align-baseline' }
})
export class UiPhoneLink {
  readonly number = input.required<string>();
  readonly recordId = input<string | null>(null);
  readonly name = input<string | null>(null);

  protected readonly i18n = inject(I18nService);
  private readonly permissions = inject(PermissionService);
  private readonly toasts = inject(ToastService);
  private readonly calls = inject(CallReturnService);
  private readonly clipboard = navigator.clipboard as Clipboard | undefined;

  protected readonly tel = computed(() => telHref(this.number()));
  protected readonly wa = computed(() => whatsappHref(this.number()));
  protected readonly phoneOn = computed(() => this.permissions.moduleOn('channel_phone'));
  protected readonly whatsappOn = computed(() => this.permissions.moduleOn('channel_whatsapp'));

  protected readonly items = computed<MenuItem[]>(() => {
    const items: MenuItem[] = [];
    if (this.phoneOn() && this.tel()) {
      items.push({ label: this.i18n.t('phone.call'), icon: 'phone', run: () => this.call() });
    }
    if (this.whatsappOn() && this.wa()) {
      items.push({ label: this.i18n.t('phone.whatsapp'), icon: 'message-circle', run: () => this.whatsapp() });
    }
    items.push({ label: this.i18n.t('common.copy'), icon: 'copy', run: () => this.copy() });
    return items;
  });

  // il numero principale è un <a href="tel:">: si ricorda solo il tocco, il browser segue il link da sé
  protected onCallClick(): void {
    this.calls.arm(this.recordId(), this.name(), 'phone');
  }

  protected call(): void {
    const href = this.tel();
    if (!href) return;
    this.calls.arm(this.recordId(), this.name(), 'phone');
    this.follow({ href });
  }

  protected whatsapp(): void {
    const href = this.wa();
    if (!href) return;
    this.calls.arm(this.recordId(), this.name(), 'whatsapp');
    this.follow({ href, target: '_blank', rel: 'noopener' });
  }

  protected copy(): void {
    this.clipboard?.writeText(this.number()).then(() => this.toasts.success(this.i18n.t('common.copied')), () => undefined);
  }

  private follow(attrs: { href: string; target?: string; rel?: string }): void {
    const a = document.createElement('a');
    a.href = attrs.href;
    if (attrs.target) a.target = attrs.target;
    if (attrs.rel) a.rel = attrs.rel;
    a.hidden = true;
    document.body.append(a);
    a.click();
    a.remove();
  }
}
