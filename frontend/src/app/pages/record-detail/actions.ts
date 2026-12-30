import { HttpClient } from '@angular/common/http';
import { inject } from '@angular/core';
import { Router } from '@angular/router';
import { catchError, EMPTY, Observable, tap } from 'rxjs';

import { API_BASE_URL } from '../../core/api-config';
import { RecordContext } from '../../core/record-context';
import { ConfirmService } from '../../services/confirm.service';
import { DocumentLineService } from '../../services/document-line.service';
import { EInvoiceService } from '../../services/e-invoice.service';
import { I18nService } from '../../services/i18n';
import { PdfService } from '../../services/pdf.service';
import { RecordsService } from '../../services/records.service';
import { ToastService } from '../../services/toast.service';

// Le azioni comuni della scheda. L'elenco, con nomi e condizioni, è in core/record-actions.ts

export function duplicate(ctx: RecordContext): Observable<unknown> {
  const toasts = inject(ToastService);
  const i18n = inject(I18nService);
  const router = inject(Router);
  const objectKey = ctx.objectKey();
  return inject(RecordsService)
    .create(objectKey, { data: { ...ctx.record()?.data } })
    .pipe(
      tap((created) => {
        toasts.success(i18n.t('detail.toast.duplicated'));
        router.navigate(['/o', objectKey, created.id]);
      })
    );
}

// non torna l'Observable: con la conferma ancora aperta il pulsante sembrerebbe già al lavoro
export function remove(ctx: RecordContext): void {
  const records = inject(RecordsService);
  const toasts = inject(ToastService);
  const i18n = inject(I18nService);
  const router = inject(Router);
  const objectKey = ctx.objectKey();
  const recordId = ctx.recordId();
  inject(ConfirmService)
    .ask(i18n.t('detail.confirm.deleteRecord'))
    .then((ok) => {
      if (!ok) return;
      records.remove(objectKey, recordId).subscribe(() => {
        toasts.success(i18n.t('detail.toast.deleted'));
        router.navigate(['/o', objectKey]);
      });
    });
}

export function printPdf(ctx: RecordContext): Observable<unknown> {
  return inject(PdfService)
    .print(ctx.recordId())
    .pipe(
      tap((blob) => {
        const url = URL.createObjectURL(blob);
        const a = document.createElement('a');
        a.href = url;
        a.download = `${ctx.record()?.data['number'] ?? 'documento'}.pdf`;
        a.click();
        // senza revoke ogni stampa lascia un blob in memoria finché non ricarichi la pagina
        // Il setTimeout serve perché revocare nell'istante il click annulla il download su Firefox
        setTimeout(() => URL.revokeObjectURL(url), 1000);
      })
    );
}

// il link firmato da mandare al cliente. Rigenerarlo revoca il precedente
export function copyAcceptLink(ctx: RecordContext): Observable<unknown> {
  const toasts = inject(ToastService);
  const i18n = inject(I18nService);
  return inject(HttpClient)
    .post<{ url: string }>(`${API_BASE_URL}/api/quotes/${ctx.recordId()}/accept-link`, {})
    .pipe(
      tap((r) => {
        void navigator.clipboard.writeText(r.url);
        toasts.success(i18n.t('detail.toast.linkCopied'));
      })
    );
}

// quello che manca nella fattura lo mostra per intero il blocco e-invoice: il toast lo taglierebbe
export function generateEInvoice(ctx: RecordContext): Observable<unknown> {
  const eInvoices = inject(EInvoiceService);
  const i18n = inject(I18nService);
  const router = inject(Router);
  const invoiceId = ctx.recordId();
  eInvoices.missing.set(null);
  return eInvoices.generate(invoiceId).pipe(
    tap(() => router.navigate(['/e-invoices'])),
    catchError((err) => {
      eInvoices.missing.set({ invoiceId, message: err?.error?.message ?? i18n.t('detail.toast.generateFailed') });
      return EMPTY;
    })
  );
}

// revisione, il padre passa a "revisionato"
export function revise(ctx: RecordContext): Observable<unknown> {
  const router = inject(Router);
  return inject(DocumentLineService)
    .reviseQuote(ctx.recordId())
    .pipe(tap((revision) => router.navigate(['/o', 'quote', revision.id])));
}

export function openOrder(ctx: RecordContext): void {
  void inject(Router).navigate(['/o', 'sales_order', ctx.order()?.id]);
}

// preventivo -> ordine, crea un ordine nuovo con le stesse righe e ci porta sopra
// il preventivo resta modificabile
export function convertToOrder(ctx: RecordContext): Observable<unknown> {
  const toasts = inject(ToastService);
  const i18n = inject(I18nService);
  const router = inject(Router);
  return inject(DocumentLineService)
    .convertQuoteToOrder(ctx.recordId())
    .pipe(
      tap((order) => {
        toasts.success(i18n.t('detail.toast.orderFromQuote'));
        router.navigate(['/o', 'sales_order', order.id]);
      })
    );
}
