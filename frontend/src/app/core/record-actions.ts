import { Observable } from 'rxjs';

import { convertToOrder, copyAcceptLink, duplicate, generateEInvoice, printPdf, openOrder, remove, revise } from '../pages/record-detail/actions';
import { TranslationKey } from '../services/i18n';
import { IconName } from './object-icons';
import { RecordContext } from './record-context';

export interface RecordAction {
  id: string;
  labelKey: TranslationKey;
  icon: IconName;
  shortcut?: string;
  // primary: il passo successivo, uno solo (dal secondo in poi finiscono fra le altre); secondary: in vista;
  // menu: dentro "Altro"; danger: in fondo ad "Altro"
  kind: 'primary' | 'secondary' | 'menu' | 'danger';
  // letto dentro un computed: può usare i signal del contesto
  when(ctx: RecordContext): boolean;
  // Può chiamare inject(). Se torna un Observable la pagina lo avvia, e fino alla fine il pulsante mostra che lavora
  run(ctx: RecordContext): Observable<unknown> | void;
}

const PRINTABLE = ['quote', 'sales_order', 'delivery_note', 'invoice'];

// I pulsanti della scheda di un record, nell'ordine in cui si vedono
export const RECORD_ACTIONS: RecordAction[] = [
  { id: 'duplicate', labelKey: 'detail.duplicate', icon: 'copy', kind: 'menu', when: (ctx) => ctx.canWrite(), run: duplicate },
  { id: 'edit', labelKey: 'detail.edit', icon: 'pencil', kind: 'secondary', when: (ctx) => ctx.editable(), run: (ctx) => ctx.editing.set(true) },
  { id: 'delete', labelKey: 'detail.delete', icon: 'trash', kind: 'danger', when: (ctx) => ctx.removable(), run: remove },
  { id: 'print', labelKey: 'detail.printPdf', icon: 'printer', kind: 'menu', when: (ctx) => PRINTABLE.includes(ctx.objectKey()), run: printPdf },
  {
    id: 'accept-link',
    labelKey: 'detail.acceptLink',
    icon: 'link',
    kind: 'menu',
    when: (ctx) => ctx.objectKey() === 'quote' && !ctx.record()?.data['acceptedAt'] && ctx.editable(),
    run: copyAcceptLink
  },
  { id: 'e-invoice', labelKey: 'detail.einvoice', icon: 'file-code', kind: 'menu', when: (ctx) => ctx.objectKey() === 'invoice' && ctx.canWrite(), run: generateEInvoice },
  { id: 'revise', labelKey: 'detail.newRevision', icon: 'repeat', kind: 'menu', when: (ctx) => ctx.objectKey() === 'quote' && ctx.editable(), run: revise },
  { id: 'to-order', labelKey: 'detail.toOrder', icon: 'package-check', kind: 'primary', when: (ctx) => ctx.objectKey() === 'quote' && ctx.editable() && !ctx.order()?.converted, run: convertToOrder },
  { id: 'open-order', labelKey: 'detail.openOrder', icon: 'package-check', kind: 'primary', when: (ctx) => !!ctx.order()?.id, run: openOrder },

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
