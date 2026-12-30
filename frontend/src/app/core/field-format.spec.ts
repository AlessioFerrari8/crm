import { FieldDef } from '../models/object-type';
import { fieldCell } from './field-format';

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
