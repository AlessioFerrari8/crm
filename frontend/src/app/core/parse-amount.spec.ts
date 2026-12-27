import { parseAmount } from './parse-amount';

describe('parseAmount', () => {
  const ita = (text: string) => parseAmount(text, ',');
  const en = (text: string) => parseAmount(text, '.');

  it.each([
    ['1.234,56', 1234.56], ['1234,56', 1234.56], ['1234.56', 1234.56], ['1,234.56', 1234.56], ['1.234', 1234], ['12.5', 12.5],
    ['1.234.567,8', 1234567.8], ['1.234.567', 1234567], ['0.125', 0.125], ['0,5', 0.5], [',5', 0.5], ['80,', 80], ['0', 0],
    ['-12,50', -12.5], ['€ 1.234,56', 1234.56], ['1.234,56 €', 1234.56], ['EUR 80', 80], ['1 234,56', 1234.56], ['1\u00a0234,56', 1234.56], ["1'234,56", 1234.56]
  ])('reads %s', (text, n) => expect(ita(text)).toBe(n));

  it('follows the chosen separator when the text could mean two things', () => {
    expect([ita('1.234'), en('1.234'), ita('1,234'), en('1,234')]).toEqual([1234, 1.234, 1.234, 1234]);
  });

  it('tells an empty field from something that is not an amount', () => {
    expect([ita(''), ita('  ')]).toEqual([null, null]);
    expect(['abc', '€', '12a', '1,2,3', '1.23.456', '12.34,5', '1,234,56', '--1', '.', '1e5'].map(ita)).toEqual(Array(10).fill(undefined));
  });
});
