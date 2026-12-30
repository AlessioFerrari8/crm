import { FieldDef, FieldType } from '../models/object-type';
import { DEFAULT_PREFERENCE } from '../models/user-preference';
import { fieldCell, formatFieldValue, setFormatPreference } from './field-format';

const phone = { id: 'f', key: 'f', label: 'Telefono', type: 'PHONE', config: null, options: [] } as unknown as FieldDef;

describe('fieldCell', () => {
  it('links a phone number through telHref, adding the Italian prefix when missing', () => {
    expect(fieldCell(phone, '0461 123456')).toEqual({ kind: 'link', text: '0461 123456', href: 'tel:+390461123456' });
    expect(fieldCell(phone, '+41 (0)79 123 45 67')).toEqual({ kind: 'link', text: '+41 (0)79 123 45 67', href: 'tel:+41791234567' });
  });

  it('keeps a phone field as plain text when the number is not valid', () => {
    expect(fieldCell(phone, 'nessun numero')).toEqual({ kind: 'text', text: 'nessun numero' });
    expect(fieldCell(phone, '123')).toEqual({ kind: 'text', text: '123' });
  });
});

describe('dates in the format the user chose', () => {
  const read = (type: FieldType, raw: unknown) => formatFieldValue({ ...phone, type }, raw);
  // costruito con l'ora di chi guarda: vale in ogni fuso
  const at = new Date(2026, 11, 31, 15, 30, 45);
  afterEach(() => setFormatPreference(DEFAULT_PREFERENCE));

  it('writes date and time without seconds', () => {
    expect(read('DATETIME', at.toISOString())).toBe('31/12/2026 15:30');
    // un TIMESTAMP arriva come numero
    expect(read('TIMESTAMP', at.getTime())).toBe('31/12/2026 15:30');
    setFormatPreference({ ...DEFAULT_PREFERENCE, dateFormat: 'yyyy-MM-dd' });
    expect(read('DATETIME', at.toISOString())).toBe('2026-12-31 15:30');
    expect(read('DATE', at.toISOString())).toBe('2026-12-31');
  });

  it('leaves a day without a time, and what is not a date, as they are', () => {
    expect(read('DATE', '2026-12-31')).toBe('31/12/2026');
    expect(read('DATETIME', '2026-12-31')).toBe('31/12/2026');
    expect(read('DATETIME', 'boh')).toBe('boh');
  });
});
