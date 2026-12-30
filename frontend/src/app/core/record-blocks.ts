import { InputSignal, Type } from '@angular/core';

import { CUSTOMER_KEYS } from '../models/customer';
import { DOCUMENT_KEYS } from '../models/document-line';
import { RecordContext } from './record-context';

// il componente di un blocco ha un solo input, il record aperto
export interface RecordBlockComponent {
  readonly ctx: InputSignal<RecordContext>;
}

export interface RecordBlock {
  type: string;
  area: 'main' | 'aside';
  // posto nella pagina, dall'alto
  order: number;
  // largo quanto la pagina, sotto le due colonne: per una tabella che stretta non si legge
  wide?: boolean;
  // letto dentro un computed: può usare i signal del contesto
  when(ctx: RecordContext): boolean;
  load(): Promise<Type<RecordBlockComponent>>;
}

// Le sezioni della scheda di un record
export const RECORD_BLOCKS: RecordBlock[] = [
  {
    type: 'e-invoice',
    area: 'main',
    order: 10,
    when: (ctx) => ctx.objectKey() === 'invoice',
    load: () => import('../pages/record-detail/blocks/e-invoice-block').then((m) => m.EInvoiceBlock)
  },
  {
    type: 'fields',
    area: 'main',
    order: 20,
    when: (ctx) => !CUSTOMER_KEYS.includes(ctx.objectKey()),
    load: () => import('../pages/record-detail/blocks/fields-block').then((m) => m.FieldsBlock)
  },
  {
    type: 'links',
    area: 'aside',
    order: 30,
    when: () => true,
    load: () => import('../pages/record-detail/blocks/links-block').then((m) => m.LinksBlock)
  },
  {
    // le righe solo sui documenti: sugli altri tipi la tabella non avrebbe senso
    type: 'lines',
    area: 'main',
    wide: true,
    order: 40,
    when: (ctx) => DOCUMENT_KEYS.includes(ctx.objectKey()),
    load: () => import('../pages/record-detail/blocks/lines-block').then((m) => m.LinesBlock)
  },
  {
    type: 'time',
    area: 'aside',
    order: 70,
    when: (ctx) => ctx.moduleOn('projects') && ctx.canRead('time'),
    load: () => import('../pages/record-detail/blocks/time-block').then((m) => m.TimeBlock)
  },
  {
    type: 'files',
    area: 'aside',
    order: 80,
    when: () => true,
    load: () => import('../pages/record-detail/blocks/files-block').then((m) => m.FilesBlock)
  },

  // lane: guscio

  // lane: oggi

  // lane: cronologia
  {
    // al centro di questi c'è la cronologia
    type: 'customer-fields',
    area: 'aside',
    order: 10,
    when: (ctx) => CUSTOMER_KEYS.includes(ctx.objectKey()),
    load: () => import('../pages/record-detail/blocks/fields-block').then((m) => m.FieldsBlock)
  },
  {
    type: 'related',
    area: 'aside',
    order: 25,
    when: () => true,
    load: () => import('../features/timeline/related').then((m) => m.RelatedPanels)
  },
  {
    type: 'timeline',
    area: 'main',
    order: 50,
    when: () => true,
    load: () => import('../features/timeline/timeline-block').then((m) => m.TimelineBlock)
  },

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
