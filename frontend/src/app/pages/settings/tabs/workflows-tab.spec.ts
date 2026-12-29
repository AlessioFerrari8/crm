import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { describe, expect, it } from 'vitest';

import { API_BASE_URL } from '../../../core/api-config';
import { Workflow } from '../../../models/admin';
import { I18nService } from '../../../services/i18n';
import { WorkflowsTab } from './workflows-tab';

describe('workflows tab', () => {
  const broken: Workflow = {
    id: 'w1',
    name: 'Rinnovo',
    description: null,
    trigger: { type: 'schedule', cron: 'ogni mattina' },
    conditions: null,
    actions: [],
    graph: { nodes: [{ id: 'trigger', type: 'trigger', x: 40, y: 40, data: { type: 'schedule' } }], edges: [] },
    active: true,
    cronError: 'WORKFLOW_CRON_INVALID',
    createdAt: '2026-01-01T00:00:00Z',
    updatedAt: '2026-01-01T00:00:00Z'
  };

  it('shows a broken schedule in words and the counts of a scheduled pass', () => {
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting()] });
    TestBed.inject(I18nService).use('it');
    const http = TestBed.inject(HttpTestingController);
    const fixture = TestBed.createComponent(WorkflowsTab);
    fixture.detectChanges();

    http.expectOne(`${API_BASE_URL}/api/workflows`).flush([broken]);
    fixture.detectChanges();
    const root = fixture.nativeElement as HTMLElement;
    expect(root.textContent).toContain("L'orario di questa automazione non è valido: non partirà.");
    expect(root.textContent).not.toContain('WORKFLOW_CRON_INVALID');

    const open = [...root.querySelectorAll('button')].find((b) => b.textContent?.includes('Apri editor'))!;
    open.click();
    http.expectOne(`${API_BASE_URL}/api/workflows/w1`).flush({
      workflow: broken,
      runs: [
        {
          id: 'r1', status: 'SUCCESS', error: null, startedAt: '2026-01-02T07:00:00Z', finishedAt: '2026-01-02T07:00:01Z',
          steps: [], checkedRecords: 12, matchedRecords: 1, failedRecords: 1
        },
        {
          id: 'r2', status: 'SUCCESS', error: null, startedAt: '2026-01-02T08:00:00Z', finishedAt: '2026-01-02T08:00:01Z',
          steps: [], checkedRecords: null, matchedRecords: null, failedRecords: null
        }
      ]
    });
    fixture.detectChanges();
    http.expectOne((r) => r.url.endsWith('/api/objects')).flush([]);
    expect(root.textContent).toContain('12 controllati · 1 trovato · 1 fallito');
    expect(root.textContent?.match(/controllati/g)).toHaveLength(1);
    expect(root.textContent).toContain("L'orario di questa automazione non è valido: non partirà.");
  });

  it('shows the trigger in words and disables run on an inactive automation with the reason', () => {
    const inactive: Workflow = {
      ...broken,
      id: 'w2',
      name: 'Benvenuto',
      trigger: { type: 'record.created' },
      active: false,
      cronError: null
    };
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting()] });
    TestBed.inject(I18nService).use('it');
    const http = TestBed.inject(HttpTestingController);
    const fixture = TestBed.createComponent(WorkflowsTab);
    fixture.detectChanges();
    http.expectOne(`${API_BASE_URL}/api/workflows`).flush([inactive]);
    fixture.detectChanges();
    const root = fixture.nativeElement as HTMLElement;
    expect(root.textContent).toContain('Record creato');
    expect(root.textContent).not.toContain('record.created');
    const run = [...root.querySelectorAll('button')].find((b) => b.textContent?.trim() === 'Esegui')!;
    expect(run.disabled).toBe(true);
    expect(run.getAttribute('title')).toBe('Spenta: attivala per eseguirla');

    run.click();
    fixture.detectChanges();
    http.expectNone((r) => r.url.endsWith('/run'));
    expect(root.textContent).not.toContain('in coda');

    const open = [...root.querySelectorAll('button')].find((b) => b.textContent?.includes('Apri editor'))!;
    open.click();
    http.expectOne(`${API_BASE_URL}/api/workflows/w2`).flush({ workflow: inactive, runs: [] });
    fixture.detectChanges();
    http.expectOne((r) => r.url.endsWith('/api/objects')).flush([]);
    fixture.detectChanges();
    expect(root.textContent).toContain('Spenta: attivala per eseguirla');
    const editorRun = [...root.querySelectorAll('button')].find((b) => b.textContent?.trim() === 'Esegui')!;
    expect(editorRun.disabled).toBe(true);
  });
});
