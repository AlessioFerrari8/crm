import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';

import { ActivitiesService } from './activities.service';
import { TimelineService } from './timeline.service';

describe('timeline services', () => {
  let http: HttpTestingController;
  let activities: ActivitiesService;

  beforeEach(() => {
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting()] });
    http = TestBed.inject(HttpTestingController);
    activities = TestBed.inject(ActivitiesService);
  });
  afterEach(() => http.verify());

  const call = (method: string, end: string) => http.expectOne((r) => r.method === method && r.url.endsWith(end));

  it('counts the writes that succeed, not the reads and the refusals', () => {
    activities.get('a1').subscribe();
    call('GET', '/api/activities/a1').flush({ id: 'a1' });
    activities.create({ kind: 'call' }).subscribe({ error: () => undefined });
    call('POST', '/api/activities').flush({}, { status: 400, statusText: 'x' });
    expect(activities.changed()).toBe(0);

    activities.create({ kind: 'call', outcome: 'answered', recordIds: ['r1'] }).subscribe();
    const post = call('POST', '/api/activities');
    expect(post.request.body).toEqual({ kind: 'call', outcome: 'answered', recordIds: ['r1'] });
    post.flush({ id: 'a1' });
    activities.update('a1', { body: 'due righe' }).subscribe();
    call('PATCH', '/api/activities/a1').flush({ id: 'a1' });
    activities.remove('a1').subscribe();
    call('DELETE', '/api/activities/a1').flush(null);
    activities.touch();
    expect(activities.changed()).toBe(4);
  });

  it('asks for a page with its kinds, and for all of them without the parameter', () => {
    const timeline = TestBed.inject(TimelineService);
    timeline.page('r1', [], 30).subscribe();
    const all = call('GET', '/api/records/r1/timeline').request;
    expect(all.params.toString()).toBe('limit=30');
    timeline.page('r1', ['note', 'file'], 30, 'abc').subscribe();
    const some = call('GET', '/api/records/r1/timeline').request;
    expect(some.params.toString()).toBe('limit=30&kinds=note,file&cursor=abc');
  });
});
