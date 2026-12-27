import { Service, computed, effect, signal } from '@angular/core';

export type Theme = 'light' | 'dark';
// quello che l'utente ha scelto; 'system' segue il dispositivo
export type ThemeChoice = Theme | 'system';

const STORAGE_KEY = 'theme-choice';
// la versione di prima salvava qui anche il tema preso dal sistema, senza che nessuno l'avesse scelto
const OLD_KEY = 'theme';

// Chiaro, a meno che l'utente non scelga altro. Lo stesso calcolo sta nello script di index.html, che lo applica prima di Angular
@Service()
export class ThemeService {
  private readonly systemDark = signal(false);
  private readonly _choice = signal<ThemeChoice>('light');
  readonly choice = this._choice.asReadonly();
  readonly theme = computed<Theme>(() => {
    const choice = this._choice();
    return choice === 'system' ? (this.systemDark() ? 'dark' : 'light') : choice;
  });

  constructor() {
    const query = window.matchMedia?.('(prefers-color-scheme: dark)');
    this.systemDark.set(query?.matches ?? false);
    query?.addEventListener?.('change', (e) => this.systemDark.set(e.matches));
    this._choice.set(readChoice(this.systemDark()));
    effect(() => document.documentElement.setAttribute('data-theme', this.theme()));
  }

  set(choice: ThemeChoice): void {
    this._choice.set(choice);
    localStorage.setItem(STORAGE_KEY, choice);
  }
}

function readChoice(systemDark: boolean): ThemeChoice {
  const stored = localStorage.getItem(STORAGE_KEY);
  if (stored === 'light' || stored === 'dark' || stored === 'system') return stored;
  // scuro su un dispositivo chiaro: l'aveva scelto lui
  return localStorage.getItem(OLD_KEY) === 'dark' && !systemDark ? 'dark' : 'light';
}
