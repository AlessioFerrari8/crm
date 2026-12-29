import { en } from './en';
import { it as italian } from './it';

const placeholders = (text: string) => [...text.matchAll(/\{(\w+)\}/g)].map((m) => m[1]).sort();

// le aree si leggono dal disco, così una nuova è controllata senza aggiungerla qui. I tipi di node non sono fra le dipendenze
interface Fs {
  readdirSync(path: string): string[];
  readFileSync(path: string, encoding: 'utf8'): string;
}
const { process } = globalThis as unknown as { process: { getBuiltinModule(name: 'node:fs'): Fs } };
const fs = process.getBuiltinModule('node:fs');

function areas(lang: 'it' | 'en'): Record<string, string[]> {
  const dir = `src/app/i18n/${lang}`;
  return Object.fromEntries(
    fs.readdirSync(dir).map((file) => [
      file,
      [...fs.readFileSync(`${dir}/${file}`, 'utf8').matchAll(/^ +'([^']+)':/gm)].map((m) => m[1])
    ])
  );
}

describe('dictionaries', () => {
  const itDict: Record<string, string> = italian;
  const enDict: Record<string, string> = en;
  const itAreas = areas('it');
  const enAreas = areas('en');

  it('have the same key set', () => {
    expect(Object.keys(enDict).sort()).toEqual(Object.keys(itDict).sort());
  });

  it('use the same interpolation placeholders in both languages', () => {
    const mismatched = Object.keys(itDict).filter(
      (key) => placeholders(itDict[key]).join() !== placeholders(enDict[key] ?? '').join()
    );
    expect(mismatched).toEqual([]);
  });

  it('have the same areas in both languages', () => {
    expect(Object.keys(enAreas).sort()).toEqual(Object.keys(itAreas).sort());
  });

  for (const area of Object.keys(itAreas)) {
    it(`${area} has the same keys in both languages`, () => {
      expect([...(enAreas[area] ?? [])].sort()).toEqual([...itAreas[area]].sort());
    });
  }

  it('uses Italian for the reset password actions', () => {
    expect(italian['users.resetPassword']).toBe('Reimposta password');
    expect(italian['auditAction.password_reset']).toBe('Password reimpostata');
  });

  it('uses neutral wording for creating records', () => {
    expect(italian['list.newOf']).toBe('Nuovo: {what}');
    expect(italian['list.drawerNew']).toBe('Nuovo: {label}');
    expect(italian['palette.action.new']).toBe('Nuovo: {label}');
  });

  it('define each key in one area only, and every area is in the index', () => {
    const all = Object.values(itAreas).flat().sort();
    expect(all.filter((key, i) => key === all[i - 1])).toEqual([]);
    expect(all).toEqual(Object.keys(itDict).sort());
  });
});
