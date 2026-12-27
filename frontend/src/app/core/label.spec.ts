import { I18nService } from '../services/i18n';
import { labelOf, pluralOf } from './label';

describe('labelOf and pluralOf', () => {
  const i18n = new I18nService();
  const before = i18n.lang();
  afterEach(() => i18n.use(before));

  const type = {
    label: 'Contatto',
    pluralLabel: 'Contatti',
    labels: { it: { one: 'Contatto', many: 'Contatti' }, en: { one: 'Contact', many: 'Contacts' } }
  };

  it('follow the chosen language', () => {
    i18n.use('en');
    expect([labelOf(type), pluralOf(type)]).toEqual(['Contact', 'Contacts']);
    expect(labelOf({ label: 'Nome', labels: { it: 'Nome', en: 'First name' } })).toBe('First name');
    i18n.use('it');
    expect([labelOf(type), pluralOf(type)]).toEqual(['Contatto', 'Contatti']);
  });

  it('fall back to the single name when the language is missing', () => {
    i18n.use('en');
    expect(labelOf({ label: 'Nome' })).toBe('Nome');
    expect(labelOf({ label: 'Nome', labels: null })).toBe('Nome');
    expect(labelOf({ label: 'Nome', labels: { it: 'Nome', en: '' } })).toBe('Nome');
    expect(pluralOf({ label: 'Lead', pluralLabel: 'Leads', labels: { it: { one: 'Lead', many: 'Lead' } } })).toBe('Leads');
  });

  it('are empty without a definition', () => {
    expect(labelOf(null)).toBe('');
    expect(pluralOf(undefined)).toBe('');
  });
});
