import { parseWhatsapp } from './whatsapp-paste';

const local = (y: number, m: number, d: number, h = 0, min = 0, s = 0) => new Date(y, m - 1, d, h, min, s).getTime();

describe('parseWhatsapp', () => {
  it('reads the Italian Android export and groups it by day', () => {
    const text = [
      '29/12/26, 09:15 - Mario Rossi: Buongiorno, quando arriva il preventivo?',
      '29/12/26, 09:20 - Anna Bianchi: Te lo mando oggi.',
      '30/12/26, 17:32 - Mario Rossi: Perfetto, grazie.',
      ''
    ].join('\n');
    const days = parseWhatsapp(text);
    expect(days.map((d) => d.day)).toEqual(['2026-12-29', '2026-12-30']);
    expect(days[0].messages).toEqual([
      { at: new Date(local(2026, 12, 29, 9, 15)), author: 'Mario Rossi', text: 'Buongiorno, quando arriva il preventivo?' },
      { at: new Date(local(2026, 12, 29, 9, 20)), author: 'Anna Bianchi', text: 'Te lo mando oggi.' }
    ]);
    expect(days[0].lastAt.getTime()).toBe(local(2026, 12, 29, 9, 20));
    expect(days[0].text).toBe('09:15 Mario Rossi: Buongiorno, quando arriva il preventivo?\n09:20 Anna Bianchi: Te lo mando oggi.');
    expect(days[1].text).toBe('17:32 Mario Rossi: Perfetto, grazie.');
  });

  it('reads the US English export with AM/PM and month before day', () => {
    const text = [
      '12/30/26, 5:32 PM - Mario: Can you send the invoice?',
      '12/30/26, 5:35 PM - Anna: Yes, tomorrow morning.',
      '12/31/26, 8:05 AM - Mario: Thanks!'
    ].join('\n');
    const days = parseWhatsapp(text);
    expect(days.map((d) => d.day)).toEqual(['2026-12-30', '2026-12-31']);
    expect(days[0].messages[0]).toEqual({ at: new Date(local(2026, 12, 30, 17, 32)), author: 'Mario', text: 'Can you send the invoice?' });
    expect(days[0].messages[1].at.getTime()).toBe(local(2026, 12, 30, 17, 35));
    expect(days[1].messages[0].at.getTime()).toBe(local(2026, 12, 31, 8, 5));
    expect(days[1].text).toBe('08:05 Mario: Thanks!');
  });

  it('reads the iPhone export with brackets, seconds and invisible characters', () => {
    const text = [
      '[\u200e30/12/2026, 17:32:10] Mario Rossi: Ecco il file',
      '[\u200e30/12/2026, 17:33:05\u202f] Anna: Grazie',
      '[\u200e31/12/2026, 09:00:00] Mario Rossi: A domani'
    ].join('\n');
    const days = parseWhatsapp(text);
    expect(days.map((d) => d.day)).toEqual(['2026-12-30', '2026-12-31']);
    expect(days[0].messages).toEqual([
      { at: new Date(local(2026, 12, 30, 17, 32, 10)), author: 'Mario Rossi', text: 'Ecco il file' },
      { at: new Date(local(2026, 12, 30, 17, 33, 5)), author: 'Anna', text: 'Grazie' }
    ]);
  });

  it('reads the text copied from WhatsApp Web, with the time before the date', () => {
    const text = [
      '[17:32, 30/12/2026] Mario Rossi: Arriva oggi?',
      'È urgente',
      '[17:40, 30/12/2026] +39 333 1234567: Sì',
      '[9:05, 31/12/2026] Mario Rossi: Grazie'
    ].join('\n');
    expect(parseWhatsapp(text).map((d) => [d.day, d.text])).toEqual([
      ['2026-12-30', '17:32 Mario Rossi: Arriva oggi?\nÈ urgente\n17:40 +39 333 1234567: Sì'],
      ['2026-12-31', '09:05 Mario Rossi: Grazie']
    ]);
  });

  it('tells day and month of WhatsApp Web like in the exports', () => {
    const us = parseWhatsapp(['[5:32 PM, 12/5/2026] Mario: Dinner?', '[12:04\u202fAM, 12/30/2026] Anna: Good night'].join('\n'));
    expect(us.map((d) => d.lastAt.getTime())).toEqual([local(2026, 12, 5, 17, 32), local(2026, 12, 30, 0, 4)]);
    // le 17 non sono un giorno: nessun numero della data supera 12
    expect(parseWhatsapp('[17:32, 05/12/2026] Mario: A dicembre').map((d) => d.day)).toEqual(['2026-12-05']);
  });

  it('keeps continuation lines inside the message before', () => {
    const text = [
      '30/12/26, 10:00 - Mario: Prima riga',
      'seconda riga dello stesso messaggio',
      'terza riga',
      '30/12/26, 10:05 - Anna: Risposta',
      'altra riga della risposta'
    ].join('\n');
    const days = parseWhatsapp(text);
    expect(days).toHaveLength(1);
    expect(days[0].messages).toHaveLength(2);
    expect(days[0].messages[0].text).toBe('Prima riga\nseconda riga dello stesso messaggio\nterza riga');
    expect(days[0].messages[1].text).toBe('Risposta\naltra riga della risposta');
    expect(days[0].text).toContain('10:00 Mario: Prima riga\nseconda riga dello stesso messaggio\nterza riga');
  });

  it('drops system messages without an author and their continuation lines', () => {
    const text = [
      '30/12/26, 09:00 - I messaggi e le chiamate sono crittografati end-to-end.',
      '30/12/26, 09:01 - Mario ha creato il gruppo "Clienti"',
      '30/12/26, 09:02 - Mario: Ciao a tutti',
      '30/12/26, 09:03 - image omitted',
      '30/12/26, 09:04 - Anna: image omitted'
    ].join('\n');
    const days = parseWhatsapp(text);
    expect(days).toHaveLength(1);
    expect(days[0].messages).toEqual([
      { at: new Date(local(2026, 12, 30, 9, 2)), author: 'Mario', text: 'Ciao a tutti' },
      { at: new Date(local(2026, 12, 30, 9, 4)), author: 'Anna', text: 'image omitted' }
    ]);
  });

  it('returns nothing when the text is not a chat export', () => {
    expect(parseWhatsapp('Ciao Mario, ci vediamo domani alle 10.'))
      .toEqual([]);
    expect(parseWhatsapp('')).toEqual([]);
    expect(parseWhatsapp('30/12/26, 17:32 - I messaggi sono crittografati')).toEqual([]);
  });

  it('reads day/month when every number is 12 or less', () => {
    const days = parseWhatsapp('05/12/26, 10:00 - Mario: A dicembre');
    expect(days.map((d) => d.day)).toEqual(['2026-12-05']);
  });

  it('uses the rest of the chat to tell month-first from day-first', () => {
    const us = parseWhatsapp(['12/05/26, 10:00 - Mario: December', '12/30/26, 10:05 - Anna: End of month'].join('\n'));
    expect(us.map((d) => d.day)).toEqual(['2026-12-05', '2026-12-30']);

    const it = parseWhatsapp(['05/12/26, 10:00 - Mario: Dicembre', '30/12/26, 10:05 - Anna: Fine mese'].join('\n'));
    expect(it.map((d) => d.day)).toEqual(['2026-12-05', '2026-12-30']);
  });

  it('skips impossible dates and times', () => {
    const days = parseWhatsapp(['31/02/26, 10:00 - Mario: Non esiste', '30/12/26, 25:00 - Anna: Orario strano', '30/12/26, 11:00 - Luca: Valido'].join('\n'));
    expect(days.map((d) => d.day)).toEqual(['2026-12-30']);
    expect(days[0].messages.map((m) => m.author)).toEqual(['Luca']);
  });
});
