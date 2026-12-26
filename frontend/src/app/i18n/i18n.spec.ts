import { en } from './en';
import { it as italian } from './it';

const placeholders = (text: string) => [...text.matchAll(/\{(\w+)\}/g)].map((m) => m[1]).sort();

describe('dictionaries', () => {
  const itDict: Record<string, string> = italian;
  const enDict: Record<string, string> = en;

  it('have the same key set', () => {
    expect(Object.keys(enDict).sort()).toEqual(Object.keys(itDict).sort());
  });

  it('use the same interpolation placeholders in both languages', () => {
    const mismatched = Object.keys(itDict).filter(
      (key) => placeholders(itDict[key]).join() !== placeholders(enDict[key] ?? '').join()
    );
    expect(mismatched).toEqual([]);
  });
});
