import { Component, computed, DestroyRef, inject, signal } from '@angular/core';
import { takeUntilDestroyed, toObservable, toSignal } from '@angular/core/rxjs-interop';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { LucideAngularModule } from 'lucide-angular';
import { catchError, combineLatest, map, Observable, of, startWith, Subject, switchMap } from 'rxjs';

import { UiButton } from '../../components/ui/button';
import { UiModal } from '../../components/ui/modal';
import { UiSpinner } from '../../components/ui/spinner';
import { pluralOf } from '../../core/label';
import { NavService } from '../../core/nav';
import { IconName, resolveObjectIcon } from '../../core/object-icons';
import { PermissionService } from '../../core/permissions';
import { SettingsPagesService } from '../../core/settings-pages';
import { ObjectType } from '../../models/object-type';
import { I18nService, TranslationKey } from '../../services/i18n';
import { ObjectTypeService } from '../../services/object-type.service';
import { AuthService } from '../../services/auth.service';
import { RecordsService } from '../../services/records.service';
import { SetupService } from '../setup/setup.service';
import { AppModule, changed, dependents, ModuleChange, ModuleGroup } from './modules.models';
import { InvoiceNumberDialog } from './invoice-number';
import { InvoiceNumbering, ModulesService } from './modules.service';
import { Simplify } from './simplify';

const GROUPS: { id: ModuleGroup; labelKey: TranslationKey }[] = [
  { id: 'sales', labelKey: 'nav.group.sales' },
  { id: 'money', labelKey: 'nav.group.money' },
  { id: 'work', labelKey: 'nav.group.work' },
  { id: 'channels', labelKey: 'modules.group.channels' },
  { id: 'other', labelKey: 'nav.group.other' }
];

const ICON_OF: Record<string, IconName> = {
  contacts: 'users', leads: 'trending-up', quotes: 'file-text', contracts: 'file-signature', marketing: 'megaphone',
  tasks: 'check-square', projects: 'folder-kanban', service: 'wrench', support: 'life-buoy', stock: 'package',
  invoices: 'receipt', payments: 'banknote', accounting: 'book-open', suppliers: 'truck',
  channel_phone: 'phone', channel_meetings: 'video', channel_email: 'mail', channel_whatsapp: 'message-circle', cards_sync: 'user',
  documents: 'folder', reports: 'chart-column', agents: 'key'
};

// quello che si sta per spegnere, da confermare
interface SwitchOff {
  name: string;
  // quanto resta salvato; null se non si è potuto contare
  records: number | null;
  others: AppModule[];
  run(): void;
}

// l'ultimo cambiamento fatto
interface Notice {
  text: string;
  // il modulo o il tipo appena acceso, per "Apri"
  opened: string | null;
  undo: (() => void) | null;
  undoLabel?: string;
}

// Impostazioni > Moduli: cosa usa l'azienda. Quello che è spento sparisce dal programma, i dati restano
@Component({
  selector: 'app-modules-page',
  imports: [InvoiceNumberDialog, LucideAngularModule, RouterLink, Simplify, UiButton, UiModal, UiSpinner],
  templateUrl: './modules-page.html'
})
export class ModulesPage {
  protected readonly i18n = inject(I18nService);
  private readonly service = inject(ModulesService);
  private readonly objectTypes = inject(ObjectTypeService);
  private readonly records = inject(RecordsService);
  private readonly permissions = inject(PermissionService);
  private readonly nav = inject(NavService);
  private readonly settings = inject(SettingsPagesService);
  private readonly destroyRef = inject(DestroyRef);
  private readonly setup = inject(SetupService);
  private readonly user = inject(AuthService).user;
  private readonly router = inject(Router);
  private readonly route = inject(ActivatedRoute);

  protected readonly pluralOf = pluralOf;
  protected readonly iconOf = (m: AppModule) => resolveObjectIcon(ICON_OF[m.key]);
  protected readonly typeIcon = (t: ObjectType) => resolveObjectIcon(t.icon);

  // null finché non è arrivato
  protected readonly modules = signal<AppModule[] | null>(null);
  // i tipi creati dall'azienda
  protected readonly own = signal<ObjectType[]>([]);
  protected readonly failed = signal(false);
  protected readonly busy = signal<string | null>(null);
  protected readonly asking = signal<SwitchOff | null>(null);
  protected readonly notice = signal<Notice | null>(null);

  // solo il titolare, e non mentre deve ancora finire la configurazione guidata
  protected readonly canSimplify = computed(() => {
    const user = this.user();
    const now = user?.installation;
    return !!now && user.roles.includes('owner') && (now.setupDone || !now.fresh);
  });
  private readonly query = toSignal(this.route.queryParamMap, { requireSync: true });
  protected readonly simplifying = computed(() => this.canSimplify() && this.query().get('simplify') === '1');

  private readonly reload$ = new Subject<void>();

  // null se le fatture sono spente o se chi guarda non vede la numerazione
  protected readonly numbering = signal<InvoiceNumbering | null>(null);
  protected readonly numberingAsked = signal(false);
  protected readonly canNumber = computed(() => this.permissions.can('numbering', 'write'));
  private readonly invoicesOn = computed(() => this.modules()?.find((m) => m.key === 'invoices')?.enabled);

  protected readonly groups = computed(() =>
    GROUPS.map((g) => ({ ...g, modules: (this.modules() ?? []).filter((m) => m.group === g.id) })).filter((g) => g.modules.length > 0)
  );

  // dove porta "Apri": la prima lista o pagina del modulo che è nel menu, o la sua pagina nelle impostazioni
  protected readonly openRoute = computed(() => {
    const key = this.notice()?.opened;
    if (!key) return null;
    const module = this.modules()?.find((m) => m.key === key);
    const entries = this.nav.sections().flatMap((s) => s.entries);
    const wanted = module ? [...module.types, ...module.pages] : [key];
    const entry = wanted.map((id) => entries.find((e) => e.id === id)).find((e) => e);
    const page = this.settings.groups().flatMap((g) => g.pages).find((p) => p.module === key);
    return entry?.route ?? (page ? `/settings/${page.path}` : null);
  });

  constructor() {
    combineLatest([this.reload$.pipe(startWith(undefined)), toObservable(this.i18n.lang)])
      .pipe(
        switchMap(() => this.service.list().pipe(catchError(() => of(null)))),
        takeUntilDestroyed()
      )
      .subscribe((modules) => {
        this.failed.set(!modules);
        if (modules) this.modules.set(modules);
      });
    this.loadOwn();
    this.offerUndo();
    this.followInvoices();
  }

  protected numbered(numbering: InvoiceNumbering): void {
    this.numbering.set(numbering);
    this.numberingAsked.set(false);
  }

  // quando le fatture si accendono qui, da sole o con altri moduli, e non c'è ancora un numero, lo si chiede subito
  private followInvoices(): void {
    let before: boolean | undefined;
    toObservable(this.invoicesOn)
      .pipe(
        switchMap((on) => {
          const turnedOn = before === false && on === true;
          before = on;
          const read = on && this.permissions.can('numbering', 'read');
          return (read ? this.service.invoiceNumbering().pipe(catchError(() => of(undefined))) : of(undefined)).pipe(
            map((numbering) => ({ numbering: numbering ?? null, turnedOn }))
          );
        }),
        takeUntilDestroyed()
      )
      .subscribe(({ numbering, turnedOn }) => {
        this.numbering.set(numbering);
        this.numberingAsked.set(turnedOn && this.canNumber() && numbering?.lastUsed === null && numbering.next === 1);
      });
  }

  protected retry(): void {
    this.reload$.next();
  }

  protected simplify(open: boolean): void {
    this.router.navigate([], { relativeTo: this.route, queryParams: { simplify: open ? 1 : null }, queryParamsHandling: 'merge', replaceUrl: !open });
  }

  protected simplified(): void {
    this.reload$.next();
    this.offerUndo();
    this.simplify(false);
  }

  protected switchModule(module: AppModule, event: Event): void {
    // l'interruttore si sposta quando il server ha risposto
    event.preventDefault();
    if (this.busy()) return;
    const run = () => this.service.set(module.key, !module.enabled);
    if (!module.enabled) {
      this.start(module.key, run(), (change) => this.applied(change, module.key));
      return;
    }
    const others = dependents(module.key, this.modules()!);
    this.asking.set({
      name: module.name,
      records: [module, ...others].reduce((sum, m) => sum + m.records, 0),
      others,
      run: () => this.start(module.key, run(), (change) => this.applied(change, null))
    });
  }

  protected switchType(type: ObjectType, event: Event): void {
    event.preventDefault();
    if (this.busy()) return;
    if (!type.enabled) {
      this.setType(type, true);
      return;
    }
    this.busy.set(type.key);
    this.records
      .query(type.key, { pageSize: 1 })
      .pipe(map((r) => r.total), catchError(() => of(null)), takeUntilDestroyed(this.destroyRef))
      .subscribe((records) => {
        this.busy.set(null);
        this.asking.set({ name: pluralOf(type), records, others: [], run: () => this.setType(type, false) });
      });
  }

  protected confirm(request: SwitchOff): void {
    this.asking.set(null);
    request.run();
  }

  protected keptText(request: SwitchOff): string {
    const n = request.records;
    if (n === null) return this.i18n.t('modules.off.keptAll');
    if (n === 0) return this.i18n.t('modules.off.empty');
    return n === 1 ? this.i18n.t('modules.off.keptOne') : this.i18n.t('modules.off.kept', { n: n.toLocaleString(this.i18n.locale()) });
  }

  protected confirmLabel(request: SwitchOff): string {
    const n = request.others.length + 1;
    if (n === 1) return this.i18n.t('modules.off.confirm');
    return n === 2 ? this.i18n.t('modules.off.confirmBoth') : this.i18n.t('modules.off.confirmAll', { n });
  }

  private setType(type: ObjectType, enabled: boolean): void {
    this.start(type.key, this.service.setType(type.key, enabled), () => {
      this.loadOwn();
      this.notice.set({
        text: this.i18n.t(enabled ? 'modules.turnedOn' : 'modules.turnedOff', { names: pluralOf(type) }),
        opened: enabled ? type.key : null,
        undo: () => this.setType(type, !enabled)
      });
    });
  }

  private applied(change: ModuleChange, opened: string | null): void {
    const names = changed(this.modules() ?? [], change.modules).map((m) => m.name);
    this.modules.set(change.modules);
    const token = change.undoToken;
    this.notice.set(
      token && names.length > 0
        ? {
            text: this.i18n.t(opened ? 'modules.turnedOn' : 'modules.turnedOff', { names: names.join(', ') }),
            opened,
            undo: () => this.start('undo', this.service.undo(token), (back) => this.undone(back))
          }
        : null
    );
  }

  private offerUndo(): void {
    const last = this.setup.undoable();
    if (!last) return;
    this.notice.set({
      text: this.i18n.t('simplify.done'),
      opened: null,
      undoLabel: this.i18n.t('simplify.undo'),
      undo: () =>
        this.start('undo', this.setup.undo(last.undoToken), () => {
          this.reload$.next();
          this.notice.set({ text: this.i18n.t('modules.undone'), opened: null, undo: null });
        })
    });
  }

  private undone(back: ModuleChange): void {
    this.modules.set(back.modules);
    this.notice.set({ text: this.i18n.t('modules.undone'), opened: null, undo: null });
  }

  // se il server rifiuta, il motivo lo dice l'avviso comune: qui si rilegge com'è davvero
  private start<T>(key: string, call: Observable<T>, done: (result: T) => void): void {
    if (this.busy()) return;
    this.busy.set(key);
    call.pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: (result) => {
        this.busy.set(null);
        done(result);
      },
      error: () => {
        this.busy.set(null);
        this.notice.set(null);
        this.reload$.next();
      }
    });
  }

  private loadOwn(): void {
    if (!this.permissions.can('page', 'write')) return;
    this.objectTypes
      .loadAll()
      .pipe(catchError(() => of<ObjectType[]>([])), takeUntilDestroyed(this.destroyRef))
      .subscribe((types) => this.own.set(types.filter((t) => !t.system)));
  }
}
