import { fromLocalInput, toLocalInput } from './date-time';

describe('date and time of a field', () => {
  // costruite con l'ora di chi guarda: valgono in ogni fuso. In Italia l'ora cambia il 29 marzo e il 25 ottobre 2026
  for (const [m, d] of [[2, 28], [2, 29], [2, 30], [9, 24], [9, 25], [9, 26]]) {
    it(`keeps the hour on ${d}/${m + 1}`, () => {
      const iso = new Date(2026, m, d, 12, 30).toISOString();
      const local = `2026-${String(m + 1).padStart(2, '0')}-${d}T12:30`;
      expect(toLocalInput(iso)).toBe(local);
      expect(fromLocalInput(local)).toBe(iso);
    });
  }

  it('reads a bare date as midnight here', () => expect(toLocalInput('2026-03-29')).toBe('2026-03-29T00:00'));

  it('keeps nothing as nothing', () => {
    expect(toLocalInput(null)).toBe('');
    expect(toLocalInput('boh')).toBe('');
    expect(fromLocalInput('')).toBe('');
  });
});
