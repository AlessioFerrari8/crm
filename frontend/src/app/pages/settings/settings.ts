import { Component, computed, inject, signal, WritableSignal } from '@angular/core';

import { AuthService } from '../../services/auth.service';
import { ApiKeysTab } from './tabs/apikeys-tab';
import { AuditTab } from './tabs/audit-tab';
import { CompanyTab } from './tabs/company-tab';
import { ObjectsTab } from './tabs/objects-tab';
import { RolesTab } from './tabs/roles-tab';
import { UsersTab } from './tabs/users-tab';
import { WebhooksTab } from './tabs/webhooks-tab';
import { WorkflowsTab } from './tabs/workflows-tab';
import { PdfTemplatesTab } from './tabs/pdf-templates-tab';
import { MailboxesTab } from './tabs/mailboxes-tab';
import { I18nService } from '../../services/i18n';

type Tab = 'objects' | 'users' | 'apikeys' | 'workflows' | 'webhooks' | 'audit' | 'roles' | 'company' | 'pdf' | 'mailboxes';

// ruoli che possono gestire l'organizzazione (anagrafica azienda): allineati al gate backend
// user/WRITE, ma ristretti agli admin "di organizzazione".
const ORG_ADMIN_ROLES = ['owner', 'admin', 'manager'];

// Settings a tab con stato locale (niente routing per-tab, stesso approccio dell'originale React)
@Component({
  selector: 'app-settings',
  standalone: true,
  imports: [ObjectsTab, UsersTab, ApiKeysTab, WorkflowsTab, WebhooksTab, AuditTab, RolesTab, CompanyTab, PdfTemplatesTab, MailboxesTab],
  templateUrl: './settings.html'
})
export class Settings {
  private readonly auth = inject(AuthService);

  protected readonly tab: WritableSignal<Tab> = signal('objects');

  protected readonly i18n = inject(I18nService);

  private readonly isOrgAdmin = computed(() =>
    (this.auth.user()?.roles ?? []).some((r) => ORG_ADMIN_ROLES.includes(r))
  );

  // la tab "Azienda" compare solo agli org-admin (per gli altri non ha senso e il salvataggio
  // sarebbe comunque negato dal backend)
  protected readonly tabs = computed<{ id: Tab; label: string }[]>(() => {
    const base: { id: Tab; label: string }[] = [
      { id: 'objects', label: this.i18n.t('settings.tab.objects') },
      { id: 'users', label: this.i18n.t('settings.tab.users') },
      { id: 'apikeys', label: this.i18n.t('settings.tab.apikeys') },
      { id: 'workflows', label: this.i18n.t('settings.tab.workflows') },
      { id: 'webhooks', label: this.i18n.t('settings.tab.webhooks') },
      { id: 'audit', label: this.i18n.t('settings.tab.audit') },
      { id: 'roles', label: this.i18n.t('settings.tab.roles') },
      { id: 'pdf', label: 'PDF' },
      { id: 'mailboxes', label: this.i18n.t('settings.tab.mailboxes') }
    ];
    if (this.isOrgAdmin()) {
      base.push({ id: 'company', label: this.i18n.t('settings.tab.company') });
    }
    return base;
  });
}
