import { computed, inject, Service } from '@angular/core';
import { LucideIconData } from 'lucide-angular';

import { ObjectTypeService } from '../services/object-type.service';
import { I18nService, TranslationKey } from '../services/i18n';
import { pluralOf } from './label';
import { IconName, resolveObjectIcon } from './object-icons';
import { PermissionService } from './permissions';

export type NavGroup = 'today' | 'customers' | 'sales' | 'work' | 'money' | 'stock' | 'other';

export interface NavItem {
  id: string;
  labelKey: TranslationKey;
  icon: IconName;
  route: string;
  group: NavGroup;
  // posto nel menu, su tutte le pagine
  order: number;
  // si vede solo a chi può leggere questa risorsa
  resource?: string;
  // si vede solo se questo modulo è acceso
  module?: string;
}

// Le pagine del menu. Barra laterale (anche su telefono) e ricerca con Ctrl+K leggono da qui tramite NavService; le liste
// dei record non stanno qui, arrivano dai tipi
export const NAV_ITEMS: NavItem[] = [
  { id: 'home', labelKey: 'nav.home', icon: 'layout-dashboard', route: '/', group: 'today', order: 0 },
  { id: 'dashboards', labelKey: 'nav.dashboards', icon: 'layout-dashboard', route: '/dashboards', group: 'other', order: 10 },
  { id: 'reports', labelKey: 'nav.reports', icon: 'file-text', route: '/reports', group: 'other', order: 20, resource: 'chart' },
  { id: 'e-invoices', labelKey: 'nav.einvoices', icon: 'file-code', route: '/e-invoices', group: 'money', order: 30, resource: 'invoice' },
  { id: 'campaigns', labelKey: 'nav.campaigns', icon: 'megaphone', route: '/campaigns', group: 'other', order: 40, resource: 'campaign' },
  { id: 'duplicates', labelKey: 'nav.duplicates', icon: 'file-text', route: '/duplicates', group: 'other', order: 50 },
  { id: 'calendar', labelKey: 'nav.calendar', icon: 'calendar-days', route: '/calendar', group: 'work', order: 60 },
  { id: 'charts', labelKey: 'nav.charts', icon: 'chart-column', route: '/charts', group: 'other', order: 70, resource: 'chart' },
  { id: 'settings', labelKey: 'nav.settings', icon: 'settings', route: '/settings', group: 'other', order: 1000 },

  // lane: guscio

  // lane: oggi

  // lane: cronologia

  // lane: attivita

  // lane: moduli-avvio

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

// una voce pronta da disegnare
export interface NavEntry {
  id: string;
  label: string;
  icon: LucideIconData;
  color: string | null;
  route: string;
}

export interface NavPage extends NavEntry {
  group: NavGroup;
}

@Service()
export class NavService {
  private readonly permissions = inject(PermissionService);
  private readonly objectTypes = inject(ObjectTypeService);
  private readonly i18n = inject(I18nService);

  // le pagine di NAV_ITEMS che questo utente può aprire
  readonly pages = computed<NavPage[]>(() =>
    NAV_ITEMS.filter((i) => !i.resource || this.permissions.can(i.resource, 'read'))
      .filter((i) => !i.module || this.permissions.moduleOn(i.module))
      .sort((a, b) => a.order - b.order)
      .map((i) => ({ id: i.id, label: this.i18n.t(i.labelKey), icon: resolveObjectIcon(i.icon), color: null, route: i.route, group: i.group }))
  );

  // le liste dei tipi accesi, nell'ordine scelto nelle impostazioni. L'id è la chiave del tipo
  readonly types = computed<NavEntry[]>(() =>
    (this.objectTypes.objects() ?? [])
      .filter((o) => o.enabled && this.permissions.can(o.key, 'read'))
      .map((o) => ({ id: o.key, label: pluralOf(o), icon: resolveObjectIcon(o.icon), color: o.color, route: `/o/${o.key}` }))
  );
}
