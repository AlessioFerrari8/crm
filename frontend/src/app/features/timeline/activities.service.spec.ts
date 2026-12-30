import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';

import { ActivitiesService } from './activities.service';

describe('ActivitiesService', () => {
  let http: HttpTestingController;
  let service: ActivitiesService;

  beforeEach(() => {
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting()] });
    http = TestBed.inject(HttpTestingController);
    service = TestBed.inject(ActivitiesService);
  });

  afterEach(() => http.verify());

  it('reads, creates, updates and deletes on /api/activities, growing changed on every write', () => {
    service.get('a1').subscribe();
    http.expectOne((r) => r.url.endsWith('/api/activities/a1') && r.method === 'GET').flush({ id: 'a1' });
    expect(service.changed()).toBe(0);

    service.create({ kind: 'call', channel: 'phone' }).subscribe();
    http.expectOne((r) => r.url.endsWith('/api/activities') && r.method === 'POST').flush({ id: 'a1' });
    expect(service.changed()).toBe(1);

    service.update('a1', { outcome: 'answered' }).subscribe();
    http.expectOne((r) => r.url.endsWith('/api/activities/a1') && r.method === 'PATCH').flush({ id: 'a1' });
    expect(service.changed()).toBe(2);

    service.remove('a1').subscribe();
    http.expectOne((r) => r.url.endsWith('/api/activities/a1') && r.method === 'DELETE').flush(null);
    expect(service.changed()).toBe(3);
  });
});
