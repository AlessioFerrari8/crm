import { HttpClient } from '@angular/common/http';
import { inject, Service, signal } from '@angular/core';
import { setFormatPreference } from '../core/field-format';

import { API_BASE_URL } from '../core/api-config';
import { DEFAULT_PREFERENCE, UserPreference } from '../models/user-preference';
import { tap } from 'rxjs';
import { I18nService } from './i18n';
import { ThemeService } from './theme.service';

@Service()
export class UserPreferenceService {
    // inject servizi
    private readonly http = inject(HttpClient);
    private readonly i18n = inject(I18nService);
    private readonly theme = inject(ThemeService);
    private readonly base = `${API_BASE_URL}/api/me/preferences`;

    private readonly _pref = signal<UserPreference>(DEFAULT_PREFERENCE);
    readonly pref = this._pref.asReadonly();

    // da chiamare dopo il login, insieme al resto del bootstrap dell'app
    load() {
        return this.http.get<UserPreference>(this.base).pipe(tap((p) => {
            this._pref.set(p);
            setFormatPreference(p);
            // lingua e tema salvati valgono su ogni dispositivo
            if (p.locale === 'it' || p.locale === 'en') this.i18n.use(p.locale);
            if (p.theme === 'light' || p.theme === 'dark') this.theme.set(p.theme);
        }));
    }

    save(pref: UserPreference) {
        // un server che li conserva li manda nella GET: in quel caso vale la scelta di adesso
        const body = 'locale' in this._pref() ? { ...pref, locale: this.i18n.lang(), theme: this.theme.theme() } : pref;
        return this.http.put<UserPreference>(this.base, body).pipe(tap((p) => {
            this._pref.set(p)
            setFormatPreference(p)
        }));
    }

    toggleLanguage(): void {
      this.i18n.toggle();
      this.keepChoice();
    }

    toggleTheme(): void {
      this.theme.toggle();
      this.keepChoice();
    }

    private keepChoice(): void {
      if ('locale' in this._pref()) this.save(this._pref()).subscribe();
    }

    reset(): void {
      this._pref.set(DEFAULT_PREFERENCE);
      setFormatPreference(DEFAULT_PREFERENCE);
    }

}
