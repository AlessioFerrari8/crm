import { ObjectType } from '../../models/object-type';
import { I18nService } from '../../services/i18n';
import { panelViews } from './related-view';
import { RelatedPanel } from './timeline.models';

const field = (key: string, type: string, label = key, more = {}) => ({ key, type, label, ...more });
const types = [
  {
    key: 'quote', label: 'Offerta', pluralLabel: 'Offerte', icon: 'file-text',
    fields: [field('number', 'TEXT'), field('total', 'CURRENCY'), field('status', 'STATUS', 'Stato', { options: [{ value: 'sent', label: 'Inviata' }] }), field('validUntil', 'DATE', 'Valida fino al'), field('company', 'RELATION', 'Cliente'), field('agent', 'RELATION', 'Agente')]
  },
  { key: 'reminder', label: 'Promemoria', pluralLabel: 'Promemoria', icon: null, fields: [field('dueAt', 'DATETIME', 'Quando'), field('done', 'BOOLEAN', 'Fatto')] }
] as unknown as ObjectType[];
const panel = (more: Partial<RelatedPanel>): RelatedPanel => ({
  objectKey: 'quote', label: 'Preventivi', field: 'company', fieldLabel: 'company', count: 1, canCreate: true,
  columns: [{ key: 'number', label: '', type: 'TEXT' }, { key: 'total', label: '', type: 'CURRENCY' }, { key: 'status', label: '', type: 'STATUS' }, { key: 'validUntil', label: '', type: 'DATE' }],
  rows: [], ...more
});

describe('related records in words', () => {
  beforeEach(() => new I18nService().use('it'));

  it('writes each value by its type, once, and says which date it is', () => {
    const [quotes] = panelViews([panel({ rows: [{ id: 'q1', title: 'PREV-1', status: 'sent', values: { number: 'PREV-1', total: 1200, status: 'sent', validUntil: '2027-03-31' } }] })], types);
    // il nome del tipo è quello scelto nelle impostazioni
    expect(quotes).toMatchObject({ id: 'quote.company', plural: 'Offerte', singular: 'Offerta', role: '' });
    expect(quotes.rows).toEqual([{ id: 'q1', title: 'PREV-1', status: 'Inviata', details: '1.200,00\u00a0€ · Valida\u00a0fino\u00a0al\u00a031/03/2027' }]);
  });

  it('leaves out what is empty and says only a yes', () => {
    const rows = [{ id: 'a', title: 'Chiamare', status: null, values: { dueAt: null, done: false } }, { id: 'b', title: 'Scrivere', status: null, values: { dueAt: null, done: true } }];
    const columns = [{ key: 'dueAt', label: '', type: 'DATETIME' as const }, { key: 'done', label: '', type: 'BOOLEAN' as const }];
    expect(panelViews([panel({ objectKey: 'reminder', columns, rows })], types)[0].rows.map((r) => r.details)).toEqual(['', 'Fatto']);
  });

  it('names the field only when a type points here twice, and drops a type that is off', () => {
    const views = panelViews([panel({}), panel({ field: 'agent' }), panel({ objectKey: 'reminder' }), panel({ objectKey: 'contract' })], types);
    expect(views.map((v) => [v.id, v.role])).toEqual([['quote.company', 'Cliente'], ['quote.agent', 'Agente'], ['reminder.company', '']]);
  });
});
