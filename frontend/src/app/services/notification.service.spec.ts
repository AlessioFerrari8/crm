import { provideHttpClient } from '@angular/common/http';
import { provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';

import { NotificationService } from './notification.service';

describe('notification stream', () => {
  afterEach(() => vi.unstubAllGlobals());

  // il service worker terrebbe aperta la connessione delle schede già chiuse
  it('does not go through the service worker', () => {
    const urls: string[] = [];
    vi.stubGlobal('EventSource', class {
      constructor(url: string) { urls.push(url); }
      addEventListener(): void { /* non serve */ }
    });
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting()] });
    TestBed.inject(NotificationService).openConnection();
    expect(urls).toHaveLength(1);
    expect(urls[0]).toContain('ngsw-bypass');
  });
});
