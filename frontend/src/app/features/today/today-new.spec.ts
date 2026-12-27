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
});
