import { HttpClient, provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';

import { AuthService } from '../services/auth.service';
import { API_BASE_URL } from './api-config';
import { authInterceptor } from './auth.interceptor';

const me = `${API_BASE_URL}/api/auth/me`;
const refresh = `${API_BASE_URL}/api/auth/refresh`;
const url = `${API_BASE_URL}/api/things`;
const fail = (status: number) => ({ status, statusText: 'x' });

describe('session', () => {
  let http: HttpTestingController;
  let auth: AuthService;
  const get = (path = url) => {
    const result: { ok?: unknown; status?: number } = {};
    TestBed.inject(HttpClient).get(path).subscribe({ next: (v) => (result.ok = v), error: (e) => (result.status = e.status) });
    return result;
  };

  beforeEach(() => {
    TestBed.configureTestingModule({ providers: [provideHttpClient(withInterceptors([authInterceptor])), provideHttpClientTesting()] });
    http = TestBed.inject(HttpTestingController);
    auth = TestBed.inject(AuthService);
    auth.load().subscribe();
    http.expectOne(me).flush({ userId: 'u1', name: 'Anna', roles: [] });
  });
  afterEach(() => http.verify());

  it('survives a missing permission', () => {
    const r = get();
    http.expectOne(url).flush({}, fail(403));
    http.expectNone(refresh);
    expect(r.status).toBe(403);
    expect(auth.isAuthenticated()).toBe(true);
  });

  it('is renewed once for all the requests that find it expired', () => {
    const a = get(url + '/a');
    const b = get(url + '/b');
    http.expectOne(url + '/a').flush({}, fail(401));
    http.expectOne(url + '/b').flush({}, fail(401));
    http.expectOne(refresh).flush({});
    http.expectOne(url + '/a').flush('a');
    http.expectOne(url + '/b').flush({}, fail(500));
    expect(a.ok).toBe('a');
    expect(b.status).toBe(500);
    expect(auth.isAuthenticated()).toBe(true);
  });

  it('ends only when the server refuses to renew it', () => {
    get();
    http.expectOne(url).flush({}, fail(401));
    http.expectOne(refresh).flush({}, fail(502));
    expect(auth.isAuthenticated()).toBe(true);
    get();
    http.expectOne(url).flush({}, fail(401));
    http.expectOne(refresh).flush({}, fail(401));
    expect(auth.isAuthenticated()).toBe(false);
  });

  it('renews the session for /me too, when the program is reopened', () => {
    auth.load().subscribe();
    http.expectOne(me).flush({}, fail(401));
    http.expectOne(refresh).flush({});
    http.expectOne(me).flush({ userId: 'u2', name: 'Anna', roles: [] });
    expect(auth.user()?.userId).toBe('u2');
  });

  it('keeps the session when the renewal is throttled or cannot be reached', () => {
    for (const status of [429, 503, 0]) {
      auth.load().subscribe();
      http.expectOne(me).flush({}, fail(401));
      if (status) http.expectOne(refresh).flush({}, fail(status));
      else http.expectOne(refresh).error(new ProgressEvent('error'));
      expect(auth.isAuthenticated()).toBe(true);
    }
  });

  it('does not renew after a refused login', () => {
    get(`${API_BASE_URL}/api/auth/login`);
    http.expectOne(`${API_BASE_URL}/api/auth/login`).flush({}, fail(401));
    http.expectNone(refresh);
  });
});
