import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { describe, expect, it } from 'vitest';

import { QuickCreateService } from '../../services/quick-create.service';
import { Today } from './today';

describe('today new task', () => {
  it('opens the short form and reads the day again after saving', () => {
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([])] });
    const fixture = TestBed.createComponent(Today);
    const http = TestBed.inject(HttpTestingController);
    const day = () => http.expectOne((r) => r.url.includes('/today'));
    day().flush({ greetingName: 'Anna', date: '2041-03-10', blocks: [], canCreate: ['task'], firstSteps: [], numbers: null });
    fixture.detectChanges();

    (fixture.nativeElement.querySelector('header button') as HTMLButtonElement).click();
    const [request] = TestBed.inject(QuickCreateService).requests();
    expect(request.form).toBe('task');

    request.done!({ id: 't1', objectKey: 'task', title: 'Richiamare' });
    day();
  });

  it('hides the setup steps one by one, for good', () => {
    localStorage.setItem('today.firstStepsHidden', 'true');
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([])] });
    const fixture = TestBed.createComponent(Today);
    const http = TestBed.inject(HttpTestingController);
    const firstSteps = ['simplify', 'customer'].map((key) => ({ key, done: false, route: `/${key}` }));
    http.expectOne((r) => r.url.endsWith('/today')).flush({ greetingName: 'Anna', date: '2041-03-10', blocks: [], canCreate: [], firstSteps, money: null });
    fixture.detectChanges();
    const links = () => [...fixture.nativeElement.querySelectorAll('a')].map((a: HTMLAnchorElement) => a.getAttribute('href'));
    expect(links()).toEqual(['/simplify']);

    (fixture.nativeElement.querySelector('li button') as HTMLButtonElement).click();
    http.expectOne((r) => r.method === 'POST' && r.url.endsWith('/today/steps/simplify/hide')).flush(null);
    fixture.detectChanges();
    expect(links()).toEqual([]);
    localStorage.removeItem('today.firstStepsHidden');
  });
});
