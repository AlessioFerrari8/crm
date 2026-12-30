import { signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { provideHttpClientTesting } from '@angular/common/http/testing';
import { provideRouter } from '@angular/router';
import { describe, expect, it } from 'vitest';

import { AuthService } from '../../services/auth.service';
import { I18nService } from '../../services/i18n';
import { TodayRows } from './today-rows';
import { TodayItem } from './today.models';

const rossi = { id: 'c1', objectKey: 'company', title: 'Rossi' };
const base: TodayItem = {
  id: 'e1', objectKey: 'calendar_event', title: 'Sopralluogo', subtitle: null, at: '2041-03-10T08:00:00Z', amount: null,
  customer: rossi, overdue: false, canComplete: false, status: null
};

function rows(blockKey: string, items: TodayItem[], user: object = {}): HTMLElement {
  TestBed.configureTestingModule({
    providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([]), { provide: AuthService, useValue: { user: signal(user) } }]
  });
  TestBed.inject(I18nService).use('it');
  const fixture = TestBed.createComponent(TodayRows);
  fixture.componentRef.setInput('items', items);
  fixture.componentRef.setInput('blockKey', blockKey);
  fixture.componentRef.setInput('done', new Set());
  fixture.detectChanges();
  return fixture.nativeElement as HTMLElement;
}

const button = (page: HTMLElement) => page.querySelector<HTMLAnchorElement>('a.btn');

describe('today rows that lead to writing', () => {
  it('asks how a meeting went from the page of its customer', () => {
    const link = button(rows('outcome', [base]))!;
    expect(link.getAttribute('href')).toBe('/o/company/c1?log=meeting&event=e1');
    expect(link.textContent!.trim()).toBe('Scrivi com\'è andata');
    expect(link.getAttribute('aria-label')).toBe('Scrivi com\'è andata: Sopralluogo');
  });

  it('asks it from the meeting itself when its customer cannot be seen', () => {
    expect(button(rows('outcome', [{ ...base, customer: null }]))!.getAttribute('href')).toBe('/o/calendar_event/e1?log=meeting&event=e1');
  });

  it('offers to log a call to who has been silent', () => {
    const link = button(rows('recontact', [{ ...base, ...rossi, customer: null }]))!;
    expect(link.getAttribute('href')).toBe('/o/company/c1?log=call');
    expect(link.textContent!.trim()).toBe('Registra chiamata');
  });

  it.each([
    ['the module is off', { disabledModules: ['channel_phone'] }],
    ['activities cannot be written', { permissions: { activity: { read: true, write: false, execute: false, scope: 'ALL' } } }]
  ])('does not offer to log a call when %s', (_, user) => {
    const page = rows('recontact', [{ ...base, ...rossi, customer: null }], user);
    expect(button(page)).toBeNull();
    expect(page.textContent).toContain('Rossi');
  });

  it('leaves the other blocks as they are', () => {
    expect(button(rows('waiting', [base]))).toBeNull();
  });
});
