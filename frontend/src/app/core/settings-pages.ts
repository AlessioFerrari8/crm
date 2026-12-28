import { computed, inject, Service, Type } from '@angular/core';

import { AuthService } from '../services/auth.service';
import { TranslationKey } from '../services/i18n';
import { PermissionService } from './permissions';

export type SettingsGroup = 'company' | 'people' | 'customise' | 'connections' | 'me';

export interface SettingsPage {
  // si apre a /settings/<path>
  path: string;
  // anche titolo della scheda del browser
  labelKey: TranslationKey;
  group: SettingsGroup;
  // chi può scrivere questa risorsa vede la pagina; null: la vedono tutti
  resource: string | null;
  // pagina solo da leggere: basta il permesso di lettura
  readOnly?: boolean;
  // in più, solo per chi ha uno di questi ruoli
  roles?: string[];
  // si vede solo se questo modulo è acceso
  module?: string;
  load(): Promise<Type<unknown>>;
}

// ordine dei gruppi nell'elenco
export const SETTINGS_GROUPS: SettingsGroup[] = ['company', 'people', 'customise', 'connections', 'me'];

// ruoli che possono gestire l'organizzazione (anagrafica azienda): allineati al gate backend
// user/WRITE, ma ristretti agli admin "di organizzazione".
const ORG_ADMINS = ['owner', 'admin', 'manager'];

// Le pagine delle impostazioni. Nel gruppo si vedono in questo ordine. Il titolo lo mette la cornice (pages/settings)
export const SETTINGS_PAGES: SettingsPage[] = [
  {
    path: 'company',
    labelKey: 'settings.tab.company',
    group: 'company',
    resource: 'user',
    roles: ORG_ADMINS,
    load: () => import('../pages/settings/tabs/company-tab').then((m) => m.CompanyTab)
  },
  {
    path: 'audit',
    labelKey: 'settings.tab.audit',
    group: 'company',
    resource: 'user',
    readOnly: true,
    load: () => import('../pages/settings/tabs/audit-tab').then((m) => m.AuditTab)
  },
  {
    path: 'users',
    labelKey: 'settings.tab.users',
    group: 'people',
    resource: 'user',
    load: () => import('../pages/settings/tabs/users-tab').then((m) => m.UsersTab)
  },
  {
    path: 'roles',
    labelKey: 'settings.tab.roles',
    group: 'people',
    resource: 'user',
    load: () => import('../pages/settings/tabs/roles-tab').then((m) => m.RolesTab)
  },
  {
    path: 'objects',
    labelKey: 'settings.tab.objects',
    group: 'customise',
    resource: 'page',
    load: () => import('../pages/settings/tabs/objects-tab').then((m) => m.ObjectsTab)
  },
  {
    path: 'workflows',
    labelKey: 'settings.tab.workflows',
    group: 'customise',
    resource: 'workflow',
    load: () => import('../pages/settings/tabs/workflows-tab').then((m) => m.WorkflowsTab)
  },
  {
    path: 'pdf',
    labelKey: 'settings.tab.pdf',
    group: 'customise',
    resource: 'page',
    load: () => import('../pages/settings/tabs/pdf-templates-tab').then((m) => m.PdfTemplatesTab)
  },
  {
    path: 'mailboxes',
    labelKey: 'settings.tab.mailboxes',
    group: 'connections',
    resource: 'apikey',
    module: 'channel_email',
    load: () => import('../pages/settings/tabs/mailboxes-tab').then((m) => m.MailboxesTab)
  },
  {
    path: 'apikeys',
    labelKey: 'settings.tab.apikeys',
    group: 'connections',
    resource: 'apikey',
    module: 'agents',
    load: () => import('../pages/settings/tabs/apikeys-tab').then((m) => m.ApiKeysTab)
  },
  {
    path: 'webhooks',
    labelKey: 'settings.tab.webhooks',
    group: 'connections',
    resource: 'workflow',
    load: () => import('../pages/settings/tabs/webhooks-tab').then((m) => m.WebhooksTab)
  },
  {
    path: 'preferences',
    labelKey: 'prefs.title',
    group: 'me',
    resource: null,
    load: () => import('../pages/preferences/preferences').then((m) => m.Preferences)
  },

  // lane: guscio

  // lane: oggi

  // lane: cronologia

  // lane: attivita

  // lane: moduli-avvio
  {
    path: 'modules',
    labelKey: 'settings.tab.modules',
    group: 'customise',
    resource: 'module',
    load: () => import('../features/modules/modules-page').then((m) => m.ModulesPage)
  },

  // lane: documenti

  // lane: email

  // lane: importa

  // lane: fatture

  // lane: lista

  // lane: trattative

  // lane: incassi

  // lane: costruttore

  // lane: calendario

  // lane: contabilita

  // lane: acquisti-magazzino

  // lane: automazioni

  // lane: ricorrenze

  // lane: carddav

  // lane: lingue

  // lane: pacchetti

  // lane: registro-demo

  // lane: notifiche-push
];

@Service()
export class SettingsPagesService {
  private readonly permissions = inject(PermissionService);
  private readonly user = inject(AuthService).user;

  // i gruppi con le sole pagine che questo utente può aprire, senza quelli vuoti
  readonly groups = computed<{ group: SettingsGroup; pages: SettingsPage[] }[]>(() =>
    SETTINGS_GROUPS.map((group) => ({ group, pages: SETTINGS_PAGES.filter((p) => p.group === group && this.canOpen(p)) }))
      .filter((g) => g.pages.length > 0)
  );

  canOpen(page: SettingsPage): boolean {
    if (page.resource && !this.permissions.can(page.resource, page.readOnly ? 'read' : 'write')) return false;
    if (page.module && !this.permissions.moduleOn(page.module)) return false;
    return !page.roles || (this.user()?.roles ?? []).some((r) => page.roles!.includes(r));
  }
}
