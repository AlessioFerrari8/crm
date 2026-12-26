import { Injectable, Service, signal, WritableSignal } from '@angular/core';
import { it } from '../i18n/it';
import { en } from '../i18n/en';

export type Lang = 'it' | 'en';

// Le chiavi valide sono quelle del dizionario italiano. Usandole come tipo ottengo due cose: l'autocomplete sulle chiavi
// quando chiamo t('...'), e soprattutto la PARITÀ garantita tra le lingue -> se in en.ts manca una chiave presente in it.ts,
// il progetto non compila.
export type TranslationKey = keyof typeof it;

const DICT: Record<Lang, Record<TranslationKey, string>> = { it, en };

// copia non reattiva della lingua: serve alle funzioni che non sono in un componente
let current: Lang = readInitialLang();
document.documentElement.lang = current;

// signal che vive fuori dalla classe, così tr() (funzioni fuori da DI) lo legge e i tempalte si aggiornano
const langSignal: WritableSignal<Lang> = signal(current);

export function currentLang(): Lang {
  return langSignal();
}

// 'en-GB' e non 'en-US': giorno/mese in ordine europeo, come in italiano
export function currentLocale(): string {
  return langSignal() === 'it' ? 'it-IT' : 'en-GB';
}

// t() per le funzioni che non stanno in un componente (es. core/field-format.ts); legge il signal, quindi è reattiva
export function tr(key: TranslationKey, params?: Record<string, string | number>): string {
  const text = DICT[langSignal()][key];
  if (!params) return text;
  return text.replace(/\{(\w+)\}/g, (m, k) => (k in params ? String(params[k]) : m));
}

@Service()
export class I18nService {
  readonly lang: WritableSignal<Lang> = langSignal;

    use(lang: Lang): void {
      current = lang;
      document.documentElement.lang = lang;
      this.lang.set(lang);
      localStorage.setItem('lang', lang);
    }

    // locale per le pipe date/number (en-GB, non lo 'en' americano di default)
    locale(): string {
      return this.lang() === 'it' ? 'it-IT' : 'en-GB';
    }

    toggle(): void {
      this.use(this.lang() === 'it' ? 'en' : 'it');
    }

    // t('common.save')  /  t('list.selected', { n: 3 })  con "{n} selezionati" nel dizionario
    t(key: TranslationKey, params?: Record<string, string | number>): string {
      const text = DICT[this.lang()][key];
      if (!params) return text;
      return text.replace(/\{(\w+)\}/g, (m, k) => (k in params ? String(params[k]) : m));
    }

    // etichetta di un valore tecnico (enum, codice): enumLabel(`fieldType`, `TEXT`) -> fieldType.TEXT; se la chiave manca, mostra semplicemente
    // il valore grezzo
    enumLabel(prefix: string, value: string | null | undefined): string {
      if (value == null || value == '') return '';
      const text = (DICT[this.lang()] as Record<string, string>)[`${prefix}.${value}`];
      return text ?? String(value);
    }
}

// lingua iniziale: prima quella salvata, altrimenti autodetect dal browser, default inglese
function readInitialLang(): Lang {
  const saved = localStorage.getItem('lang');
  if (saved === 'it' || saved === 'en') return saved;
  return navigator.language.startsWith('it') ? 'it' : 'en';
}

