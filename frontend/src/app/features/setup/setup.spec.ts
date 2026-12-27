import { AppModule } from '../modules/modules.models';
import { editsOf, invoiceNumber, normalizeVat, parseLastInvoice, SetupProposal, toggled, withEdits } from './setup.models';

const module = (key: string, requires: string[] = []) => ({ key, requires, enabled: true }) as AppModule;
const modules = [module('contacts'), module('invoices', ['contacts']), module('payments', ['invoices']), module('quotes', ['contacts'])];
const proposal = (...on: string[]) => ({ modules, on }) as unknown as SetupProposal;

describe('setup', () => {
  it('turns on what a module needs, and off what needs it', () => {
    expect([...toggled(new Set(['contacts']), 'payments', modules)].sort()).toEqual(['contacts', 'invoices', 'payments']);
    expect([...toggled(new Set(['contacts', 'invoices', 'payments', 'quotes']), 'invoices', modules)]).toEqual(['contacts', 'quotes']);
  });

  it('keeps the ticks made by hand when another answer changes the proposal', () => {
    const first = proposal('contacts', 'quotes');
    const edits = editsOf(first, toggled(new Set(first.on), 'quotes', modules));
    expect(edits).toEqual({ quotes: false });
    expect([...withEdits(proposal('contacts', 'quotes', 'invoices', 'payments'), edits)]).toEqual(['contacts', 'invoices', 'payments']);
    expect([...withEdits(proposal('contacts'), { payments: true, gone: true })].sort()).toEqual(['contacts', 'invoices', 'payments']);
  });

  it('checks the VAT number like the server', () => {
    expect(normalizeVat('it 012 345 678 97')).toBe('IT01234567897');
    expect(normalizeVat('01234567890')).toBeNull();
    expect(normalizeVat('00000000000')).toBeNull();
    expect(normalizeVat('0123')).toBeNull();
  });

  it('reads the last invoice', () => {
    expect(parseLastInvoice(' 41 ')).toBe(41);
    expect(parseLastInvoice('')).toBeNull();
    expect(parseLastInvoice('41/2026')).toBeUndefined();
    expect(parseLastInvoice('999999')).toBeUndefined();
  });

  it('writes the number of the next one', () => {
    expect(invoiceNumber('FT2026-0001', 41, 2026)).toBe('FT2026-0042');
    expect(invoiceNumber('FT20260001', 41, 2026)).toBe('FT20260042');
    expect(invoiceNumber('2026/001', 1234, 2026)).toBe('2026/1235');
  });
});
