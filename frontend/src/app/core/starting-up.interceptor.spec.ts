import { HttpClient, provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';

import { API_BASE_URL } from './api-config';
import { startingUpInterceptor } from './starting-up.interceptor';

const url = `${API_BASE_URL}/api/things`;

describe('server starting up', () => {
  let http: HttpTestingController;
  const busy = () =>
    http.expectOne(url).flush({ code: 'STARTING_UP' }, { status: 503, statusText: 'x', headers: { 'Retry-After': '5' } });
  const line = () => document.body.querySelectorAll('p[role="status"]').length;

  beforeEach(() => {
    vi.useFakeTimers();
    TestBed.configureTestingModule({ providers: [provideHttpClient(withInterceptors([startingUpInterceptor])), provideHttpClientTesting()] });
    http = TestBed.inject(HttpTestingController);
  });
  afterEach(() => {
    http.verify();
    vi.useRealTimers();
  });

  it('waits and reads again, with one line only', async () => {
    let got: unknown;
    TestBed.inject(HttpClient).get(url).subscribe((v) => (got = v));
    busy();
    expect(line()).toBe(1);
    await vi.advanceTimersByTimeAsync(5000);
    busy();
    expect(line()).toBe(1);
    await vi.advanceTimersByTimeAsync(5000);
    http.expectOne(url).flush('ok');
    expect(got).toBe('ok');
    expect(line()).toBe(0);
  });

  it('does not send a write again', async () => {
    let status = 0;
    TestBed.inject(HttpClient).post(url, {}).subscribe({ error: (e) => (status = e.status) });
    busy();
    await vi.advanceTimersByTimeAsync(10_000);
    expect(status).toBe(503);
    expect(line()).toBe(0);
  });
});
