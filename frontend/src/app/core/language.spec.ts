import { HttpClient, provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';

import { I18nService } from '../services/i18n';
import { ThemeService } from '../services/theme.service';
import { UserPreferenceService } from '../services/user-preference.service';
import { DEFAULT_PREFERENCE } from '../models/user-preference';
import { API_BASE_URL } from './api-config';
import { authInterceptor } from './auth.interceptor';

describe('language and theme', () => {
  const url = `${API_BASE_URL}/api/me/preferences`;
  let http: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({ providers: [provideHttpClient(withInterceptors([authInterceptor])), provideHttpClientTesting()] });
    http = TestBed.inject(HttpTestingController);
    TestBed.inject(I18nService).use('it');
    TestBed.inject(ThemeService).set('light');
  });

  it('sends the chosen language to the server', () => {
    TestBed.inject(I18nService).use('en');
    TestBed.inject(HttpClient).get(`${API_BASE_URL}/api/things`).subscribe();
    expect(http.expectOne(`${API_BASE_URL}/api/things`).request.headers.get('Accept-Language')).toBe('en');
  });

  it('takes the saved choice and saves a new one', () => {
    const prefs = TestBed.inject(UserPreferenceService);
    prefs.load().subscribe();
    http.expectOne(url).flush({ ...DEFAULT_PREFERENCE, locale: 'en', theme: 'dark' });
    expect(TestBed.inject(I18nService).lang()).toBe('en');
    expect(TestBed.inject(ThemeService).theme()).toBe('dark');

    prefs.setLanguage('it');
    const put = http.expectOne(url);
    expect(put.request.body).toMatchObject({ locale: 'it', theme: 'dark' });
  });

  it('saves nothing on a server that does not keep the choice', () => {
    const prefs = TestBed.inject(UserPreferenceService);
    prefs.load().subscribe();
    http.expectOne(url).flush(DEFAULT_PREFERENCE);
    prefs.setTheme('dark');
    expect(TestBed.inject(ThemeService).theme()).toBe('dark');
    http.expectNone(url);
  });
});
