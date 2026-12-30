import { telHref, whatsappHref } from './phone-number';

describe('phone-number', () => {
  const cases: [string, string | null, string | null][] = [
    // cellulari italiani, con e senza prefisso, scritti in tutti i modi
    ['+39 333 123 4567', 'tel:+393331234567', 'https://wa.me/393331234567'],
    ['333 1234567', 'tel:+393331234567', 'https://wa.me/393331234567'],
    ['333-123-4567', 'tel:+393331234567', 'https://wa.me/393331234567'],
    ['333.123.4567', 'tel:+393331234567', 'https://wa.me/393331234567'],
    ['3331234567', 'tel:+393331234567', 'https://wa.me/393331234567'],
    ['393 123 4567', 'tel:+393931234567', 'https://wa.me/393931234567'],
    ['347 987 6543', 'tel:+393479876543', 'https://wa.me/393479876543'],
    ['+39 333 1234567', 'tel:+393331234567', 'https://wa.me/393331234567'],
    ['+393331234567', 'tel:+393331234567', 'https://wa.me/393331234567'],
    // fissi italiani: lo zero iniziale resta
    ['02 1234567', 'tel:+39021234567', 'https://wa.me/39021234567'],
    ['02/1234567', 'tel:+39021234567', 'https://wa.me/39021234567'],
    ['(02) 1234567', 'tel:+39021234567', 'https://wa.me/39021234567'],
    ['0461 123456', 'tel:+390461123456', 'https://wa.me/390461123456'],
    ['06.1234.5678', 'tel:+390612345678', 'https://wa.me/390612345678'],
    ['+39 02 1234567', 'tel:+39021234567', 'https://wa.me/39021234567'],
    // esteri: +, 00 e il trattino dell'America
    ['+41 79 123 45 67', 'tel:+41791234567', 'https://wa.me/41791234567'],
    ['0041 79 123 45 67', 'tel:+41791234567', 'https://wa.me/41791234567'],
    ['0044 20 7946 0958', 'tel:+442079460958', 'https://wa.me/442079460958'],
    ['+44 20 7946 0958', 'tel:+442079460958', 'https://wa.me/442079460958'],
    ['+1 (555) 123-4567', 'tel:+15551234567', 'https://wa.me/15551234567'],
    ['001 555 123 4567', 'tel:+15551234567', 'https://wa.me/15551234567'],
    ['0039 333 1234567', 'tel:+393331234567', 'https://wa.me/393331234567'],
    // 39 già davanti senza il +: con almeno 11 cifre è il prefisso, un 39x di 10 cifre resta un cellulare
    ['39 333 1234567', 'tel:+393331234567', 'https://wa.me/393331234567'],
    ['390461123456', 'tel:+390461123456', 'https://wa.me/390461123456'],
    ['39 02 1234567', 'tel:+39021234567', 'https://wa.me/39021234567'],
    ['392 1234567', 'tel:+393921234567', 'https://wa.me/393921234567'],
    // zero fra parentesi dopo un prefisso estero: si toglie; dopo +39 resta
    ['+41 (0)79 123 45 67', 'tel:+41791234567', 'https://wa.me/41791234567'],
    ['0044 (0)20 7946 0958', 'tel:+442079460958', 'https://wa.me/442079460958'],
    ['0041 (0)79 123 45 67', 'tel:+41791234567', 'https://wa.me/41791234567'],
    ['+39 (0)2 1234567', 'tel:+39021234567', 'https://wa.me/39021234567'],
    ['0039 (0)2 1234567', 'tel:+39021234567', 'https://wa.me/39021234567'],
    // interno, due numeri, etichette: vale il primo numero intero
    ['02 1234567 int. 12', 'tel:+39021234567', 'https://wa.me/39021234567'],
    ['+39 333 1234567 interno 5', 'tel:+393331234567', 'https://wa.me/393331234567'],
    ['333 1234567 / 02 1234567', 'tel:+393331234567', 'https://wa.me/393331234567'],
    ['02 1234567 - 333 1234567', 'tel:+39021234567', 'https://wa.me/39021234567'],
    ['02 1234567; 333 1234567', 'tel:+39021234567', 'https://wa.me/39021234567'],
    ['Tel. 02 1234567', 'tel:+39021234567', 'https://wa.me/39021234567'],
    ['Cell: 333 1234567 (casa)', 'tel:+393331234567', 'https://wa.me/393331234567'],
    // spazi invisibili e a capo
    ['+39\u00a0333\u202f123\u00a04567', 'tel:+393331234567', 'https://wa.me/393331234567'],
    ['02 1234567\n333 1234567', 'tel:+39021234567', 'https://wa.me/39021234567'],
    // troppo corti, senza cifre o vuoti
    ['12345', null, null],
    ['123456', null, null],
    ['+1 234', null, null],
    ['+41 79', null, null],
    ['abc', null, null],
    ['', null, null],
    ['   ', null, null],
    ['---', null, null],
    // troppo lungo
    ['+39 333 123 4567 8901', null, null]
  ];

  for (const [raw, tel, wa] of cases) {
    it(`${JSON.stringify(raw)} -> ${tel}`, () => {
      expect(telHref(raw)).toBe(tel);
      expect(whatsappHref(raw)).toBe(wa);
    });
  }
});
