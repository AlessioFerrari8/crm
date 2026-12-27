import { HttpClient } from '@angular/common/http';
import { computed, effect, inject, Service, signal } from '@angular/core';
import { NavigationEnd, Router } from '@angular/router';
import { LucideIconData } from 'lucide-angular';
import { Observable, switchMap } from 'rxjs';

import { ObjectType } from '../models/object-type';
import { IMenuEntry } from '../models/IMeResponse';
import { AuthService } from '../services/auth.service';
import { ObjectTypeService } from '../services/object-type.service';
import { I18nService, TranslationKey } from '../services/i18n';
import { API_BASE_URL } from './api-config';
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
  // si vede solo a chi può leggere questa risorsa, o almeno una di queste
  resource?: string | string[];
  // si vede solo se questo modulo è acceso
  module?: string;
}

// Le pagine del menu. Barra laterale (anche su telefono) e ricerca con Ctrl+K leggono da qui tramite NavService; le liste
// dei record non stanno qui, arrivano dai tipi
export const NAV_ITEMS: NavItem[] = [
  { id: 'home', labelKey: 'nav.home', icon: 'layout-dashboard', route: '/', group: 'today', order: 0 },
  { id: 'customers', labelKey: 'nav.customers', icon: 'users', route: '/customers', group: 'customers', order: 5, resource: ['company', 'contact'] },
  { id: 'reports', labelKey: 'nav.reports', icon: 'chart-column', route: '/reports', group: 'other', order: 20, resource: 'chart', module: 'reports' },
  { id: 'e-invoices', labelKey: 'nav.einvoices', icon: 'file-code', route: '/e-invoices', group: 'money', order: 30, resource: 'invoice', module: 'invoices' },
  { id: 'campaigns', labelKey: 'nav.campaigns', icon: 'megaphone', route: '/campaigns', group: 'other', order: 40, resource: 'campaign', module: 'marketing' },
  { id: 'duplicates', labelKey: 'nav.duplicates', icon: 'file-text', route: '/duplicates', group: 'other', order: 50 },
  { id: 'calendar', labelKey: 'nav.calendar', icon: 'calendar-days', route: '/calendar', group: 'work', order: 60, module: 'tasks' },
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
  order: number;
}

export interface NavSection {
  // first: le voci in primo piano, senza titolo
  id: NavGroup | 'first';
  label: string;
  entries: NavEntry[];
}

const SECTIONS: { id: NavGroup; labelKey: TranslationKey }[] = [
  { id: 'customers', labelKey: 'nav.group.customers' },
  { id: 'sales', labelKey: 'nav.group.sales' },
  { id: 'work', labelKey: 'nav.group.work' },
  { id: 'money', labelKey: 'nav.group.money' },
  { id: 'stock', labelKey: 'nav.group.stock' },
  { id: 'other', labelKey: 'nav.group.other' }
];

// per un server che non manda ancora navGroup
const GROUP_OF: Record<string, NavGroup> = {
  company: 'customers', contact: 'customers', lead: 'customers', supplier: 'customers',
  opportunity: 'sales', quote: 'sales', sales_order: 'sales', product: 'sales', price_book: 'sales', contract: 'sales', subscription: 'sales',
  task: 'work', project: 'work', project_task: 'work', ticket: 'work', calendar_event: 'work', visit_report: 'work', service_contract: 'work', asset: 'work',
  invoice: 'money', payment: 'money', delivery_note: 'stock'
};

// tipi aperti almeno una volta da questo browser, e se l'installazione è nata vuota sotto i suoi occhi
const USED_KEY = 'nav-used';
const FRESH_KEY = 'nav-fresh';

// il listino serve solo a chi scrive documenti o tiene il magazzino
const PRODUCT_USERS = ['quotes', 'invoices', 'stock'];

export function typeUsed(key: string, permissions: PermissionService): boolean {
  return key !== 'product' || PRODUCT_USERS.some((module) => permissions.moduleOn(module));
}

function groupOf(type: ObjectType): NavGroup {
  const known = SECTIONS.find((s) => s.id === type.navGroup)?.id;
  return known ?? GROUP_OF[type.key] ?? 'other';
}

@Service()
export class NavService {
  private readonly permissions = inject(PermissionService);
  private readonly objectTypes = inject(ObjectTypeService);
  private readonly i18n = inject(I18nService);
  private readonly auth = inject(AuthService);
  private readonly http = inject(HttpClient);

  private readonly used = signal<string[]>((localStorage.getItem(USED_KEY) ?? '').split(',').filter(Boolean));

  constructor() {
    const open = (url: string) => {
      const key = /^\/o\/([^/?#]+)/.exec(url)?.[1];
      if (!key || this.used().includes(key)) return;
      this.used.update((keys) => [...keys, key]);
      localStorage.setItem(USED_KEY, this.used().join(','));
    };
    const router = inject(Router);
    open(router.url);
    router.events.subscribe((e) => e instanceof NavigationEnd && open(e.urlAfterRedirects));
    effect(() => {
      const types = this.objectTypes.objects();
      if (types?.length && types.every((t) => t.menuVisible === false || t.hasRecords === false)) localStorage.setItem(FRESH_KEY, '1');
    });
  }

  // le pagine di NAV_ITEMS che questo utente può aprire
  readonly pages = computed<NavPage[]>(() =>
    NAV_ITEMS.filter((i) => !i.resource || [i.resource].flat().some((r) => this.permissions.can(r, 'read')))
      .filter((i) => !i.module || this.permissions.moduleOn(i.module))
      .sort((a, b) => a.order - b.order)
      .map((i) => ({ id: i.id, label: this.i18n.t(i.labelKey), icon: resolveObjectIcon(i.icon), color: null, route: i.route, group: i.group, order: i.order }))
  );

  private readonly readable = computed(() =>
    (this.objectTypes.objects() ?? []).filter((o) => o.enabled && this.permissions.can(o.key, 'read') && typeUsed(o.key, this.permissions))
  );

  // le liste dei tipi accesi, nell'ordine scelto nelle impostazioni. L'id è la chiave del tipo
  readonly types = computed<NavEntry[]>(() => this.readable().map((o) => this.entry(o)));

  // null: l'azienda non ha ancora scelto il suo menu
  private readonly menu = computed(() => this.auth.user()?.menu ?? null);

  readonly canArrange = computed(() => this.menu() !== null && this.permissions.can('module', 'write'));

  readonly sections = computed<NavSection[]>(() => {
    const menu = this.menu();
    return (menu ? this.arranged(menu.first, menu.other) : this.grouped()).filter((s) => s.entries.length > 0);
  });

  // "Metti in primo piano" e "Sposta in Altro"
  move(id: string, first: boolean): Observable<unknown> {
    return this.http.put(`${API_BASE_URL}/api/menu/${id}`, { first }).pipe(switchMap(() => this.auth.load()));
  }

  // Il menu scelto dall'azienda. "Oggi" ha già il suo posto, e una voce che chi guarda non può aprire si salta
  private arranged(first: IMenuEntry[], other: IMenuEntry[]): NavSection[] {
    const known = new Map<string, NavEntry>([...this.pages(), ...this.types()].map((e) => [e.id, e]));
    known.delete('home');
    const customers = known.get('customers');
    if (customers) known.set('customers', { ...customers, label: this.i18n.t('nav.group.customers') });
    const entries = (menu: IMenuEntry[]) => menu.map((m) => known.get(m.id)).filter((e) => e !== undefined);
    return [
      { id: 'first', label: '', entries: entries(first) },
      { id: 'other', label: this.i18n.t('nav.group.other'), entries: entries(other) }
    ];
  }

  // Il menu diviso in gruppi. In un'installazione che ha già dei dati i tipi mai usati partono in "Altro":
  // aprirne uno, o crearne un record, lo riporta nel suo gruppo
  private grouped(): NavSection[] {
    const types = this.readable().filter((o) => o.menuVisible !== false);
    const existing = types.some((o) => o.hasRecords) && !localStorage.getItem(FRESH_KEY);
    const place = (o: ObjectType) => (existing && o.hasRecords === false && !this.used().includes(o.key) ? 'other' : groupOf(o));
    const pages = this.pages().filter((p) => p.id !== 'settings');
    return SECTIONS.map(({ id, labelKey }) => {
      const own = pages.filter((p) => p.group === id);
      const entries = [
        ...own.filter((p) => p.order < 10),
        ...types.filter((o) => place(o) === id).map((o) => this.entry(o)),
        ...own.filter((p) => p.order >= 10)
      ];
      return { id, label: this.i18n.t(labelKey), entries };
    });
  }

  private entry(o: ObjectType): NavEntry {
    return { id: o.key, label: pluralOf(o), icon: resolveObjectIcon(o.icon), color: o.color, route: `/o/${o.key}` };
  }
}
