import { computed, inject, Injectable, Signal, signal, WritableSignal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { HttpErrorResponse } from '@angular/common/http';
import { catchError, Observable, of, Subject, switchMap, tap } from 'rxjs';

import { ObjectType } from '../models/object-type';
import { RecordDetailResponse, RecordItem, RecordLink, UpsertRecordDto } from '../models/record';
import { DocumentLineService, QuoteOrder } from '../services/document-line.service';
import { ObjectTypeService } from '../services/object-type.service';
import { RecordsService } from '../services/records.service';
import { PermissionService } from './permissions';

// Il record aperto. È l'unica cosa che blocchi (record-blocks.ts) e azioni (record-actions.ts) sanno della pagina.
// Va messo nei `providers` del componente che mostra il record, che poi chiama open()
@Injectable()
export class RecordContext {
  private readonly recordsService = inject(RecordsService);
  private readonly objectTypes = inject(ObjectTypeService);
  private readonly permissions = inject(PermissionService);
  private readonly documents = inject(DocumentLineService);

  private readonly target = signal({ objectKey: '', recordId: '' });
  private readonly detail: WritableSignal<RecordDetailResponse | null> = signal(null);
  private readonly _type: WritableSignal<ObjectType | null> = signal(null);
  private readonly _loading: WritableSignal<boolean> = signal(true);
  private readonly load$ = new Subject<void>();
  private readonly type$ = new Subject<string>();

  readonly objectKey = computed(() => this.target().objectKey);
  readonly recordId = computed(() => this.target().recordId);

  // null finché non è arrivato, oppure se non esiste o non si può leggere
  readonly record = computed<RecordItem | null>(() => this.detail()?.record ?? null);
  readonly outgoing = computed<RecordLink[]>(() => this.detail()?.outgoing ?? []);
  readonly incoming = computed<RecordLink[]>(() => this.detail()?.incoming ?? []);
  readonly type: Signal<ObjectType | null> = this._type.asReadonly();

  // solo per i preventivi: l'ordine che ne è nato
  private readonly _order = signal<QuoteOrder | null>(null);
  readonly order: Signal<QuoteOrder | null> = this._order.asReadonly();

  // vero solo mentre si apre un record, mai durante reload(): la pagina resta al suo posto
  readonly loading: Signal<boolean> = this._loading.asReadonly();

  // pannello di modifica aperto
  readonly editing: WritableSignal<boolean> = signal(false);

  constructor() {
    this.type$
      .pipe(
        switchMap((key) => this.objectTypes.getByKey(key).pipe(catchError(() => of(null)))),
        takeUntilDestroyed()
      )
      .subscribe((type) => this._type.set(type));

    this.load$
      .pipe(
        switchMap(() => {
          const { objectKey, recordId } = this.target();
          return this.recordsService.findOne(objectKey, recordId).pipe(catchError((err) => of(this.keepAfter(err))));
        }),
        takeUntilDestroyed()
      )
      .subscribe((detail) => {
        this.detail.set(detail);
        this._loading.set(false);
      });

    this.load$
      .pipe(
        switchMap(() => (this.objectKey() === 'quote' ? this.documents.quoteOrder(this.recordId()).pipe(catchError(() => of(null))) : of(null))),
        takeUntilDestroyed()
      )
      .subscribe((order) => this._order.set(order));
  }

  open(objectKey: string, recordId: string): void {
    const sameType = objectKey === this.objectKey();
    this.target.set({ objectKey, recordId });
    this.editing.set(false);
    this.detail.set(null);
    this._order.set(null);
    this._loading.set(true);
    if (!sameType) {
      this._type.set(null);
      this.type$.next(objectKey);
    }
    this.load$.next();
  }

  // rilegge il record dal server dopo una modifica
  reload(): void {
    this.load$.next();
  }

  // salva i campi indicati, gli altri non cambiano. Poi rilegge il record
  patch(data: Record<string, unknown>, extra: Omit<UpsertRecordDto, 'data'> = {}): Observable<RecordItem> {
    return this.recordsService
      .update(this.objectKey(), this.recordId(), { ...extra, data })
      .pipe(tap(() => this.reload()));
  }

  moduleOn(key: string): boolean {
    return this.permissions.moduleOn(key);
  }

  // per i blocchi che chiedono il permesso di una risorsa diversa dal record, come le ore
  canRead(resource: string): boolean {
    return this.permissions.can(resource, 'read');
  }

  canWrite(resource = this.objectKey()): boolean {
    return this.permissions.can(resource, 'write');
  }

  // un preventivo da cui è nata una revisione resta com'era: si modifica la revisione
  readonly superseded = computed(() => this.objectKey() === 'quote' && this.record()?.status === 'superseded');

  // i dati del record si possono cambiare. Note, file e collegamenti chiedono solo canWrite()
  editable(): boolean {
    return this.canWrite() && !this.superseded();
  }

  // si può eliminare solo se si può modificare e, con "Solo i propri", se il record è proprio
  removable(): boolean {
    return this.editable() && this.permissions.canRemove(this.objectKey(), this.record()?.ownerId);
  }

  // se una rilettura fallisce per la rete si tiene quello che c'è; se il record non c'è più, no
  private keepAfter(err: unknown): RecordDetailResponse | null {
    const gone = err instanceof HttpErrorResponse && (err.status === 404 || err.status === 403);
    return gone ? null : this.detail();
  }
}
