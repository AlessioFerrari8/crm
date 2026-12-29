import { Component, DestroyRef, WritableSignal, computed, effect, inject, Injector, signal, untracked } from '@angular/core';
import { Title } from '@angular/platform-browser';
import { takeUntilDestroyed, toObservable, toSignal } from '@angular/core/rxjs-interop';
import { ActivatedRoute, Router } from '@angular/router';
import {
  Subject,
  catchError,
  combineLatest,
  debounceTime,
  distinctUntilChanged,
  filter,
  map,
  of,
  shareReplay,
  startWith,
  switchMap,
  tap
} from 'rxjs';

import { Drawer } from '../../components/drawer/drawer';
import { FilterBuilder } from '../../components/filter-builder/filter-builder';
import { DynamicForm } from '../../components/dynamic-form/dynamic-form';
import { UiEmpty } from '../../components/ui/empty';
import { UiButton } from '../../components/ui/button';
import { UiModal } from '../../components/ui/modal';
import { UiSpinner } from '../../components/ui/spinner';
import { completeFilter, FilterGroup, NATIVE_FILTER_FIELDS } from '../../models/filter';
import { errorKey } from '../../core/error-message';
import { pageTitle } from '../../core/brand';
import { FieldCell, fieldCell, formatFieldValue } from '../../core/field-format';
import { FieldDef, pointsToOff } from '../../models/object-type';
import { PermissionService } from '../../core/permissions';
import { RecordItem, SortSpec } from '../../models/record';
import { RecordsService } from '../../services/records.service';
import { SavedView, SavedViewService } from '../../services/saved-view.service';
import { ToastService } from '../../services/toast.service';
import { RecordBoard } from '../../components/record-board/record-board';
import { RecordCalendar } from '../../components/record-calendar/record-calendar';
import { RecordImport } from '../../components/record-import/record-import';
import { ConfirmService } from '../../services/confirm.service';
import {
  ArrowDown,
  ArrowUp,
  ArrowUpDown,
  Bookmark,
  Calendar,
  Columns3,
  Download,
  LayoutList,
  Upload,
  LucideAngularModule,
  Search,
  Trash2
} from 'lucide-angular';
import { Tag } from '../../models/tag';
import { TagService } from '../../services/tag.service';
import { UserDirectory } from '../../services/user-directory.service';
import { labelOf, pluralOf } from '../../core/label';
import { ColumnCell, LIST_COLUMNS, loadColumns } from '../../core/list-columns';
import { decodeFilter, encodeFilter } from '../../core/list-link';
import { currentLocale, I18nService } from '../../services/i18n';
import { ObjectTypeService } from '../../services/object-type.service';

type RecordView = 'table' | 'board' | 'calendar';

// prepara un valore per esportazione CSV, evitando che i dati vengano interpretati come formule
function csvCell(value: string): string {
  let v = value;

  if (/^[=+\-@]/.test(v)) {
    v = "'" + v;
  }
  if (/[";\n\r]/.test(v)) {
    v = '"' + v.replace(/"/g, '""') + '"';
  }

  return v;
}

@Component({
  selector: 'app-record-list',
  standalone: true,
  imports: [UiEmpty, Drawer, FilterBuilder, DynamicForm, UiButton, UiModal, UiSpinner, RecordBoard, RecordCalendar, RecordImport, LucideAngularModule],
  templateUrl: './record-list.html'
})
export class RecordList {
  protected readonly i18n = inject(I18nService);
  protected readonly labelOf = labelOf;
  protected readonly pluralOf = pluralOf;
  private readonly route = inject(ActivatedRoute);
  protected readonly router = inject(Router);
  private readonly recordsService = inject(RecordsService);
  private readonly permissions = inject(PermissionService);
  private readonly savedViewService = inject(SavedViewService);
  private readonly toasts = inject(ToastService);
  private readonly title = inject(Title);
  private readonly confirmService = inject(ConfirmService);
  private readonly destroyRef = inject(DestroyRef);
  private readonly tagService = inject(TagService);
  private readonly injector = inject(Injector);
  private readonly directory = inject(UserDirectory);

  protected readonly loading: WritableSignal<boolean> = signal(true);
  protected readonly drawerOpen: WritableSignal<boolean> = signal(false);
  protected readonly submitting: WritableSignal<boolean> = signal(false);

  // vista corrente: tabella, board (Kanban) o calendario
  protected readonly view: WritableSignal<RecordView> = signal('table');

  protected readonly LayoutListIcon = LayoutList;
  protected readonly ColumnsIcon = Columns3;
  protected readonly CalendarIcon = Calendar;
  protected readonly SortIcon = ArrowUpDown;
  protected readonly SortAscIcon = ArrowUp;
  protected readonly SortDescIcon = ArrowDown;
  protected readonly SearchIcon = Search;
  protected readonly TrashIcon = Trash2;
  protected readonly BookmarkIcon = Bookmark;
  protected readonly DownloadIcon = Download;
  protected readonly UploadIcon = Upload;

  // pannello import CSV
  protected readonly importOpen: WritableSignal<boolean> = signal(false);

  // ricerca testuale (q, debounced), ordinamento singolo per colonna (asc/desc/nessuno)
  protected readonly search = signal('');
  protected readonly sort: WritableSignal<SortSpec[]> = signal([]);

  // paginazione risultati
  protected readonly page = signal(1);

  // selezione righe + stato del pannello azioni di massa
  protected readonly selected: WritableSignal<Set<string>> = signal(new Set());
  protected readonly bulkField = signal('');
  protected readonly bulkValue = signal('');
  protected readonly bulkPending: WritableSignal<boolean> = signal(false);

  // vista salvata applicata
  protected readonly activeView = signal<string | null>(null);
  protected readonly droppedFields = signal<string[]>([]);
  protected readonly queryError = signal<string | null>(null);

  protected readonly canWrite = computed(() => this.permissions.can(this.objectKey(), 'write'));
  protected readonly canDeleteSelected = computed(() => {
    const ids = this.selected();
    if (ids.size === 0 || !this.canWrite()) return false;
    const selected = this.records().filter((r) => ids.has(r.id));
    return selected.length === ids.size && selected.every((r) => this.permissions.canRemove(this.objectKey(), r.ownerId));
  });

  // status field -> abilita la board (le colonne). null se l'object type non ne ha uno
  protected readonly statusField = computed<FieldDef | null>(
    () => this.formFields().find((f) => f.type === 'STATUS' || f.key === 'status') ?? null
  );

  // primo campo data -> abilita il calendario. null se l'object type non ne ha
  protected readonly dateField = computed<FieldDef | null>(
    () => this.formFields().find((f) => f.type === 'DATE' || f.type === 'DATETIME') ?? null
  );

  constructor() {
    // cambiando filtri/ricerca/ordinamento si riparte dalla prima pagina (l'eventuale doppia
    // emissione criteri+pagina viene annullata dallo switchMap dello stream dati)
    effect(() => {
      this.filterGroup();
      this.search();
      this.sort();
      this.page.set(1);
    });
    effect(() => {
      if (this.columns().some((f) => f.type === 'USER')) untracked(() => this.directory.load());
    });
    // titolo della tab del browser: il plurale del tipo corrente
    effect(() => {
      const label = pluralOf(this.object());
      if (label) this.title.setTitle(pageTitle(label));
    });
    // pagina rimasta oltre l'ultima (es. filtro ristretto o record eliminati): torna alla prima
    effect(() => {
      if (!this.loading() && this.records().length === 0 && this.page() > 1) {
        this.page.set(1);
      }
    });
    // ?new=1 (dalla command palette "Nuovo <tipo>"): apre il drawer di creazione e pulisce
    // subito il parametro dall'URL, così un refresh non lo riapre
    this.route.queryParamMap.pipe(takeUntilDestroyed(this.destroyRef)).subscribe((q) => {
      this.readFilter(q.get('f'));
      if (q.get('new') === '1') {
        this.drawerOpen.set(true);
        this.writeQuery({ new: null });
      }
      if (q.get('import') === '1') {
        this.importOpen.set(true);
        this.writeQuery({ import: null });
      }
    });
    // il filtro in uso sta nell'indirizzo, così si può ricaricare e mandare il link
    effect(() => {
      const f = encodeFilter(this.filterGroup());
      untracked(() => {
        if (f !== this.route.snapshot.queryParamMap.get('f')) this.writeQuery({ f });
      });
    });
  }

  private readFilter(f: string | null): void {
    if (f === encodeFilter(this.filterGroup())) return;
    const decoded = f === null ? null : decodeFilter(f);
    this.filterGroup.set(decoded ?? { combinator: 'and', conditions: [] });
    if (f !== null && !decoded) {
      this.toasts.error(this.i18n.t('list.brokenLink'));
      this.writeQuery({ f: null });
    }
  }

  private writeQuery(queryParams: Record<string, string | null>): void {
    this.router.navigate([], { relativeTo: this.route, queryParams, queryParamsHandling: 'merge', replaceUrl: true });
  }

  // filtri avanzati (AND/OR annidati). Vuoto = nessun filtro
  protected readonly showFilters = signal(false);
  protected readonly filterGroup = signal<FilterGroup>({ combinator: 'and', conditions: [] });
  protected readonly activeFilterCount = computed(() => this.filterGroup().conditions.length);

  // trigger di ricarica (dopo una create) che si fonde con i cambi di rotta nello stream dati
  private readonly reload$ = new Subject<void>();

  // l'elenco si azzera prima della richiesta: la prima di un altro tipo partirebbe con l'ordinamento e la pagina di quello di prima
  private readonly key$ = this.route.paramMap.pipe(
    map((p) => p.get('objectKey') ?? ''),
    distinctUntilChanged(),
    tap(() => this.startOver()),
    shareReplay({ bufferSize: 1, refCount: true })
  );

  private startOver(): void {
    this.view.set('table');
    this.sort.set([]);
    this.search.set('');
    this.page.set(1);
    this.selected.set(new Set());
    this.bulkField.set('');
    this.bulkValue.set('');
    this.activeView.set(null);
    this.droppedFields.set([]);
    this.queryError.set(null);
  }

  // la chiave di rotta esposta come signal (serve a openRecord/createRecord)
  protected readonly objectKey = toSignal(this.key$, { initialValue: '' });

  // carica i record quando cambiano tipo, filtri o ordinamento
  private static readonly PAGE_SIZE = 200;

  private readonly result = toSignal(
    combineLatest([
      this.key$,
      this.reload$.pipe(startWith(undefined)),
      toObservable(this.filterGroup),
      toObservable(this.search).pipe(debounceTime(300), startWith(''), distinctUntilChanged()),
      toObservable(this.sort),
      toObservable(this.page)
    ]).pipe(
      map(([key]) => key),
      filter((key): key is string => key.length > 0),
      tap(() => {
        this.loading.set(true);
        this.queryError.set(null);
      }),
      switchMap((key) =>
        this.recordsService
          .queryAdvanced(key, {
            page: this.page(),
            pageSize: RecordList.PAGE_SIZE,
            filter: completeFilter(this.filterGroup()),
            q: this.search().trim() || undefined,
            sort: this.sort().length ? this.sort() : undefined
          })
          .pipe(
            catchError((err: unknown) => {
              this.queryError.set(this.errorText(err));
              return of(null);
            })
          )
      ),
      tap(() => this.loading.set(false))
    ),
    { initialValue: null }
  );

  private errorText(err: unknown): string {
    const key = errorKey(err);
    if (key) return this.i18n.t(key);
    const message = (err as { error?: { message?: unknown } } | null)?.error?.message;
    return typeof message === 'string' && message.length > 0 ? message : this.i18n.t('error.generic');
  }

  protected readonly pageCount = computed(() =>
    Math.max(1, Math.ceil(this.total() / RecordList.PAGE_SIZE))
  );

  // stato derivato dalla risposta
  protected readonly object = computed(() => this.result()?.object ?? null);
  protected readonly records = computed(() => this.result()?.items ?? []);
  protected readonly total = computed(() => this.result()?.total ?? 0);
  private readonly types = inject(ObjectTypeService).objects;
  protected readonly formFields = computed<FieldDef[]>(() => (this.object()?.fields ?? []).filter((f) => !pointsToOff(f, this.types())));

  // recupera i tag dei record visibili, con un'unica richiesta
  protected readonly tagsByRecord = toSignal(
    toObservable(this.records).pipe(
      map((rows) => rows.map((r) => r.id)),
      distinctUntilChanged((a, b) => a.length === b.length && a.every((id, i) => id === b[i])),
      switchMap((ids) =>
        ids.length === 0
          ? of<Record<string, Tag[]>>({})
          : this.tagService.ofRecords(ids).pipe(catchError(() => of<Record<string, Tag[]>>({})))
      )
    ),
    { initialValue: {} as Record<string, Tag[]> }
  );

  // colonne calcolate del tipo in vista, dopo quelle dei campi
  protected readonly extraColumns = computed(() => LIST_COLUMNS.filter((c) => c.type === this.object()?.key));
  private readonly extraValues = toSignal(
    toObservable(this.records).pipe(
      switchMap((rows) => loadColumns(this.extraColumns(), rows.map((r) => r.id), this.injector))
    ),
    { initialValue: {} }
  );

  protected extraCell(key: string, id: string): ColumnCell {
    const values: Record<string, Record<string, ColumnCell>> = this.extraValues();
    return values[key]?.[id] ?? { text: '' };
  }

  protected readonly tones = { success: 'text-success', warning: 'text-warning', error: 'text-error', muted: 'text-base-content/60' };

  // colonne: i field con showInList, fallback ai primi 6 (stesso criterio dell'originale)
  protected readonly columns = computed<FieldDef[]>(() => {
    const fields = this.formFields();
    const shown = fields.filter((f) => f.showInList && !f.hidden);
    return (shown.length > 0 ? shown : fields.filter((f) => !f.hidden).slice(0, 6)).sort(
      (a, b) => a.sortOrder - b.sortOrder
    );
  });

  // campi impostabili in massa (esclude i sola-lettura); e def del campo scelto (per select opzioni)
  protected readonly editableFields = computed<FieldDef[]>(() =>
    this.formFields().filter((f) => !f.readonly)
  );
  protected readonly bulkFieldDef = computed<FieldDef | null>(
    () => this.formFields().find((f) => f.key === this.bulkField()) ?? null
  );

  // cella type-aware (badge colorati, link, testo formattato) - stesso formatter del dettaglio
  protected cell(rec: RecordItem, field: FieldDef): FieldCell {
    return fieldCell(field, this.valueOf(rec, field));
  }

  // di una persona il nome, non l'id
  private valueOf(rec: RecordItem, field: FieldDef): unknown {
    const raw = field.key === 'status' ? rec.status : rec.data[field.key];
    return field.type === 'USER' && raw ? (this.directory.nameOf(String(raw)) ?? raw) : raw;
  }

  // ricerca / ordinamento
  protected onSearch(value: string): void {
    this.search.set(value);
  }

  // ciclo asc → desc → nessuno, ordinamento singolo (come il riferimento)
  protected toggleSort(field: string): void {
    const cur = this.sort()[0];
    if (!cur || cur.field !== field) this.sort.set([{ field, dir: 'asc' }]);
    else if (cur.dir === 'asc') this.sort.set([{ field, dir: 'desc' }]);
    else this.sort.set([]);
  }

  protected sortDir(field: string): 'asc' | 'desc' | null {
    const cur = this.sort()[0];
    return cur && cur.field === field ? cur.dir : null;
  }

  // selezione / azioni di massa
  protected isSelected(id: string): boolean {
    return this.selected().has(id);
  }

  protected toggleSelect(id: string): void {
    const next = new Set(this.selected());
    if (next.has(id)) next.delete(id);
    else next.add(id);
    this.selected.set(next);
  }

  protected allSelected(): boolean {
    const recs = this.records();
    return recs.length > 0 && recs.every((r) => this.selected().has(r.id));
  }

  protected toggleSelectAll(): void {
    this.selected.set(this.allSelected() ? new Set() : new Set(this.records().map((r) => r.id)));
  }

  protected clearSelection(): void {
    this.selected.set(new Set());
    this.bulkField.set('');
    this.bulkValue.set('');
  }

  // cambiando campo azzero il valore (le opzioni valide dipendono dal campo)
  protected setBulkField(key: string): void {
    this.bulkField.set(key);
    this.bulkValue.set('');
  }

  protected applyBulk(): void {
    const field = this.bulkField();
    if (!field || this.bulkPending()) return;
    this.bulkPending.set(true);
    this.recordsService
      .bulk(this.objectKey(), {
        ids: [...this.selected()],
        action: 'UPDATE',
        set: { [field]: this.bulkValue() }
      })
      .pipe(takeUntilDestroyed(this.destroyRef))
      .subscribe({
        next: () => {
          this.bulkPending.set(false);
          this.clearSelection();
          this.reload$.next();
        },
        error: () => this.bulkPending.set(false)
      });
  }

  // export CSV
  // esporta la pagina corrente (filtri/ordinamento/ricerca applicati), separatore ';' e BOM per Excel. I valori che iniziano
  // con =,+,-,@ vengono prefissati con ' (formula injection)
  protected exportCsv(): void {
    const cols = this.columns();
    const rows = this.records();
    if (rows.length === 0) return;
    const header = [this.i18n.t('list.csvHeaderTitle'), ...cols.map((c) => labelOf(c))];
    const lines = rows.map((r) => [
      r.title ?? '',
      ...cols.map((c) => {
        const text = formatFieldValue(c, this.valueOf(r, c));
        return text === '—' ? '' : text;
      })
    ]);
    const csv =
      '\uFEFF' +
      [header, ...lines].map((row) => row.map((v) => csvCell(v)).join(';')).join('\r\n');
    const blob = new Blob([csv], { type: 'text/csv;charset=utf-8' });
    const url = URL.createObjectURL(blob);
    const a = document.createElement('a');
    a.href = url;
    a.download = `${this.objectKey()}_${new Date().toISOString().slice(0, 10)}.csv`;
    a.click();
    URL.revokeObjectURL(url);
  }

  // cestino (soft-delete + ripristino)
  protected readonly trashOpen = signal(false);
  protected readonly trashItems = signal<RecordItem[]>([]);
  protected readonly trashLoading = signal(false);

  protected openTrash(): void {
    this.trashOpen.set(true);
    this.loadTrash();
  }

  private loadTrash(): void {
    this.trashLoading.set(true);
    this.recordsService
      .listTrash(this.objectKey())
      .pipe(takeUntilDestroyed(this.destroyRef))
      .subscribe({
        next: (items) => {
          this.trashItems.set(items);
          this.trashLoading.set(false);
        },
        error: () => {
          this.trashItems.set([]);
          this.trashLoading.set(false);
        }
      });
  }

  protected canRemoveRecord(rec: RecordItem): boolean {
    return this.permissions.canRemove(this.objectKey(), rec.ownerId);
  }

  protected restoreRecord(rec: RecordItem): void {
    this.recordsService
      .restore(this.objectKey(), rec.id)
      .pipe(takeUntilDestroyed(this.destroyRef))
      .subscribe(() => {
        this.toasts.success(this.i18n.t('list.toast.restored'));
        this.loadTrash();
        this.reload$.next();
      });
  }

  // non si annulla, la conferma dice cosa sparisce davvero
  protected async purgeRecord(rec: RecordItem): Promise<void> {
    const ok = await this.confirmService.ask(
      this.i18n.t('list.confirm.deleteForever', { title: rec.title || rec.id })
    );
    if (!ok) return;
    this.recordsService
      .purge(this.objectKey(), rec.id)
      .pipe(takeUntilDestroyed(this.destroyRef))
      .subscribe(() => {
        this.toasts.success(this.i18n.t('list.toast.deletedForever'));
        this.loadTrash();
      });
  }

  protected trashDate(rec: RecordItem): string {
    return new Date(rec.updatedAt).toLocaleString(currentLocale());
  }

  // viste salvate
  private readonly viewsReload$ = new Subject<void>();

  protected readonly savedViews = toSignal(
    combineLatest([this.key$, this.viewsReload$.pipe(startWith(undefined))]).pipe(
      map(([key]) => key),
      filter((key): key is string => key.length > 0),
      switchMap((key) => this.savedViewService.list(key).pipe(catchError(() => of<SavedView[]>([]))))
    ),
    { initialValue: [] as SavedView[] }
  );

  // vista attiva (solo indicatore visivo: applicare filtri/sort a mano la "sgancia")

  protected applyView(v: SavedView): void {
    const c = v.config ?? {};
    this.filterGroup.set(c.filter ?? { combinator: 'and', conditions: [] });
    this.sort.set(c.sort ?? []);
    this.search.set(c.q ?? '');
    if (c.mode === 'board' && this.statusField()) this.view.set('board');
    else if (c.mode === 'calendar' && this.dateField()) this.view.set('calendar');
    else this.view.set('table');
    this.showFilters.set((c.filter?.conditions?.length ?? 0) > 0);
    this.droppedFields.set(v.removedFields ?? []);
    this.activeView.set(v.id);
  }

  protected droppedFieldNames(): string {
    return this.droppedFields()
      .map((key) => {
        const native = NATIVE_FILTER_FIELDS.find((f) => f.key === key);
        if (native) return this.i18n.t(native.labelKey);
        const field = this.formFields().find((f) => f.key === key);
        return field ? labelOf(field) : key;
      })
      .join(', ');
  }

  protected saveCurrentView(): void {
    const name = prompt(this.i18n.t('list.promptViewName'));
    if (!name || !name.trim()) return;
    this.savedViewService
      .create(this.objectKey(), name.trim().slice(0, 100), {
        filter: completeFilter(this.filterGroup()),
        sort: this.sort(),
        q: this.search().trim() || undefined,
        mode: this.view()
      })
      .pipe(takeUntilDestroyed(this.destroyRef))
      .subscribe((v) => {
        this.activeView.set(v.id);
        this.toasts.success(this.i18n.t('list.toast.viewSaved'));
        this.viewsReload$.next();
      });
  }

  protected deleteView(v: SavedView, event: Event): void {
    event.stopPropagation();
    this.confirmService.ask(this.i18n.t('list.confirm.deleteView', { name: v.name })).then((ok) => {
      if (!ok) return;
      this.savedViewService
        .remove(v.id)
        .pipe(takeUntilDestroyed(this.destroyRef))
        .subscribe(() => {
          if (this.activeView() === v.id) this.activeView.set(null);
          this.viewsReload$.next();
        });
    });
  }

  protected deleteBulk(): void {
    const ids = [...this.selected()];
    if (ids.length === 0 || this.bulkPending()) return;
    this.confirmService.ask(this.i18n.t('list.confirm.deleteBulk', { n: ids.length })).then((ok) => {
      if (!ok) return;
      this.bulkPending.set(true);
      this.recordsService
        .bulk(this.objectKey(), { ids, action: 'DELETE' })
        .pipe(takeUntilDestroyed(this.destroyRef))
        .subscribe({
          next: () => {
            this.bulkPending.set(false);
            this.clearSelection();
            this.reload$.next();
          },
          error: () => this.bulkPending.set(false)
        });
    });
  }

  protected resetFilter(): void {
    this.filterGroup.set({ combinator: 'and', conditions: [] });
    this.droppedFields.set([]);
  }

  // ricarica richiesta da un figlio (es. la board dopo un drag & drop di stato)
  protected refresh(): void {
    this.reload$.next();
  }

  protected openRecord(rec: RecordItem): void {
    this.router.navigate(['/o', this.objectKey(), rec.id]);
  }

  protected createRecord(data: Record<string, unknown>): void {
    this.submitting.set(true);
    // azione one-shot: subscribe con teardown legato al ciclo di vita del componente
    this.recordsService
      .create(this.objectKey(), { data })
      .pipe(takeUntilDestroyed(this.destroyRef))
      .subscribe({
        next: () => {
          this.submitting.set(false);
          this.drawerOpen.set(false);
          this.toasts.success(this.i18n.t('list.toast.created'));
          this.reload$.next();
        },
        error: () => this.submitting.set(false)
      });
  }
}
