import { Component, computed, inject, signal } from '@angular/core';
import { takeUntilDestroyed, toObservable, toSignal } from '@angular/core/rxjs-interop';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { catchError, combineLatest, debounceTime, distinctUntilChanged, map, of, startWith, Subject, switchMap, tap } from 'rxjs';

import { UiEmpty } from '../../components/ui/empty';
import { PageAction, UiPageHeader } from '../../components/ui/page-header';
import { pluralOf } from '../../core/label';
import { PermissionService } from '../../core/permissions';
import { Customer, CustomerKind, CustomerPage } from '../../models/customer';
import { CustomerService } from '../../services/customer.service';
import { I18nService, TranslationKey } from '../../services/i18n';
import { ObjectTypeService } from '../../services/object-type.service';
import { QuickCreateService } from '../../services/quick-create.service';

// Tutti i clienti in un elenco solo: aziende, e privati (i contatti senza azienda)
@Component({
  selector: 'app-customers',
  imports: [RouterLink, UiEmpty, UiPageHeader],
  templateUrl: './customers.html'
})
export class Customers {
  protected readonly i18n = inject(I18nService);
  private readonly customers = inject(CustomerService);
  private readonly quick = inject(QuickCreateService);
  private readonly permissions = inject(PermissionService);
  private readonly objectTypes = inject(ObjectTypeService);
  private readonly router = inject(Router);
  private readonly route = inject(ActivatedRoute);

  // ricerca e scelta stanno nell'indirizzo: tornando indietro da una scheda si ritrova l'elenco com'era
  protected readonly q = signal(this.route.snapshot.queryParamMap.get('q') ?? '');
  protected readonly kind = signal<CustomerKind>(readKind(this.route.snapshot.queryParamMap.get('kind')));

  protected readonly chips = computed(() => {
    const all: { id: CustomerKind; labelKey: TranslationKey }[] = [
      { id: 'all', labelKey: 'customers.all' },
      { id: 'company', labelKey: 'customers.companies' },
      { id: 'private', labelKey: 'customers.privates' }
    ];
    return this.permissions.can('company', 'read') && this.permissions.can('contact', 'read') ? all : [];
  });

  protected readonly loading = signal(true);
  protected readonly failed = signal(false);
  protected readonly retry$ = new Subject<void>();
  // pagine dopo la prima
  private readonly more = signal<{ first: CustomerPage | null; items: Customer[]; next: string | null } | null>(null);

  private readonly criteria$ = combineLatest([
    toObservable(this.q).pipe(map((q) => q.trim()), debounceTime(250), startWith(this.q().trim()), distinctUntilChanged()),
    toObservable(this.kind).pipe(distinctUntilChanged())
  ]);

  private readonly first = toSignal(
    combineLatest([this.criteria$, this.retry$.pipe(startWith(undefined))]).pipe(
      tap(() => this.loading.set(true)),
      switchMap(([[q, kind]]) => this.customers.list(q, kind).pipe(catchError(() => of(null)))),
      tap((page) => {
        this.loading.set(false);
        this.failed.set(page === null);
      })
    ),
    { initialValue: null }
  );

  protected readonly items = computed(() => {
    const first = this.first();
    const more = this.more();
    return [...(first?.items ?? []), ...(more?.first === first ? more?.items ?? [] : [])];
  });
  protected readonly total = computed(() => this.first()?.total ?? null);
  protected readonly nextCursor = computed(() => {
    const more = this.more();
    return more && more.first === this.first() ? more.next : (this.first()?.nextCursor ?? null);
  });
  protected readonly filtered = computed(() => this.q().trim() !== '' || this.kind() !== 'all');

  private readonly canCreate = computed(() => this.quick.canOpen('company') || this.quick.canOpen('private'));
  protected readonly actions = computed<PageAction[]>(() =>
    this.canCreate() ? [{ label: this.i18n.t('customers.new'), primary: true, run: () => this.create() }] : []
  );
  protected readonly emptyAction = computed(() => (this.canCreate() ? this.i18n.t('customers.first') : null));

  // "Le persone ... sono fra i Contatti ...": il nome del tipo è quello scelto nelle impostazioni
  protected readonly people = computed(() => {
    const type = this.objectTypes.objects()?.find((o) => o.key === 'contact' && o.enabled);
    if (!type || !this.permissions.can('contact', 'read')) return null;
    const [before, after] = this.i18n.t('customers.people').split('{link}');
    return { before, after, link: pluralOf(type) };
  });

  constructor() {
    this.criteria$.pipe(takeUntilDestroyed()).subscribe(([q, kind]) => {
      void this.router.navigate([], { relativeTo: this.route, queryParams: { q: q || null, kind: kind === 'all' ? null : kind }, replaceUrl: true });
    });
  }

  protected create(): void {
    this.quick.openForm('customer');
  }

  // tutta la riga apre la scheda; i link dentro restano link
  protected open(c: Customer, event: MouseEvent): void {
    if ((event.target as HTMLElement).closest('a')) return;
    void this.router.navigate(['/o', c.objectKey, c.id]);
  }

  protected loadMore(): void {
    const first = this.first();
    const cursor = this.nextCursor();
    if (!cursor) return;
    const shown = this.items().slice(first?.items.length ?? 0);
    this.customers.list(this.q().trim(), this.kind(), cursor).subscribe({
      next: (page) => this.more.set({ first, items: [...shown, ...page.items], next: page.nextCursor }),
      error: () => this.failed.set(true)
    });
  }
}

function readKind(value: string | null): CustomerKind {
  return value === 'company' || value === 'private' ? value : 'all';
}
