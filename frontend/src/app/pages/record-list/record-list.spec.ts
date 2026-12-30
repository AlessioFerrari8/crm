import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { signal } from '@angular/core';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { Title } from '@angular/platform-browser';
import { ActivatedRoute, Router, convertToParamMap } from '@angular/router';
import { of } from 'rxjs';
import { describe, expect, it, vi } from 'vitest';

import { IMeResponse } from '../../models/IMeResponse';
import { FieldDef, FieldType, ObjectType } from '../../models/object-type';
import { RecordItem } from '../../models/record';
import { AuthService } from '../../services/auth.service';
import { I18nService } from '../../services/i18n';
import { RecordList } from './record-list';

const field = (key: string, type: FieldType = 'TEXT'): FieldDef => ({
  id: key,
  key,
  label: key,
  type,
  description: null,
  placeholder: null,
  required: false,
  showInList: true,
  defaultValue: null,
  min: null,
  max: null,
  step: null,
  pattern: null,
  section: null,
  width: '',
  sortOrder: 0,
  options: null,
  config: null,
  filterable: true,
  hidden: false,
  indexed: false,
  readonly: false,
  sortable: true,
  unique: false,
  icon: null
});

const taskType = (): ObjectType => ({
  id: 'o1',
  key: 'task',
  label: 'Attività',
  pluralLabel: 'Attività',
  icon: null,
  color: null,
  system: false,
  enabled: true,
  publicForm: false,
  sortOrder: 0,
  fields: [field('name')]
});

const item = (id: string, ownerId: string, title: string): RecordItem => ({
  id,
  title,
  status: null,
  ownerId,
  data: { name: title },
  createdAt: '2026-01-01T00:00:00Z',
  updatedAt: '2026-01-01T00:00:00Z'
});

const response = (items: RecordItem[] = []) => ({
  items,
  total: items.length,
  page: 1,
  pageSize: 200,
  object: taskType(),
  relationTitles: {}
});

const user = signal<Partial<IMeResponse> | null>({});

const settle = async (fixture: ComponentFixture<RecordList>) => {
  fixture.detectChanges();
  await fixture.whenStable();
  fixture.detectChanges();
};

const mount = async () => {
  const router = { navigate: vi.fn().mockResolvedValue(true) };
  const params = convertToParamMap({ objectKey: 'task' });
  const query = convertToParamMap({});
  const route = { paramMap: of(params), queryParamMap: of(query), snapshot: { paramMap: params, queryParamMap: query } };
  TestBed.configureTestingModule({
    imports: [RecordList],
    providers: [
      provideHttpClient(),
      provideHttpClientTesting(),
      { provide: AuthService, useValue: { user } },
      { provide: ActivatedRoute, useValue: route },
      { provide: Router, useValue: router },
      { provide: Title, useValue: { setTitle: vi.fn() } }
    ]
  });
  TestBed.inject(I18nService).use('it');
  const http = TestBed.inject(HttpTestingController);
  const fixture = TestBed.createComponent(RecordList);
  await settle(fixture);
  return { fixture, http, root: fixture.nativeElement as HTMLElement };
};

const queryRequests = (http: HttpTestingController) =>
  http.match((r) => r.method === 'POST' && r.url.endsWith('/api/records/task/query'));

const viewsRequests = (http: HttpTestingController) =>
  http.match((r) => r.method === 'GET' && r.url.includes('/api/views'));

describe('record list', () => {
  it('says which condition a saved view dropped', async () => {
    user.set({});
    const { fixture, http, root } = await mount();
    viewsRequests(http).forEach((r) =>
      r.flush([
        {
          id: 'v1',
          objectKey: 'task',
          name: 'Senza azienda',
          ownerId: 'u1',
          config: { filter: { combinator: 'and', conditions: [] } },
          createdAt: '2026-01-01T00:00:00Z',
          removedFields: ['company']
        }
      ])
    );
    queryRequests(http).forEach((r) => r.flush(response()));
    await settle(fixture);

    const view = [...root.querySelectorAll('button')].find((b) => b.textContent?.includes('Senza azienda'))!;
    view.click();
    fixture.detectChanges();

    expect(root.textContent).toContain('Ho tolto le condizioni che non valgono più: company.');
  });

  it('shows the message of a 400 for a filter field that no longer exists', async () => {
    user.set({});
    const { fixture, http, root } = await mount();
    viewsRequests(http).forEach((r) => r.flush([]));
    queryRequests(http).forEach((r) =>
      r.flush(
        {
          timestamp: '2026-01-01T00:00:00Z',
          status: 400,
          message: 'Il filtro usa un campo che non esiste: deleted_field.',
          code: 'FILTER_FIELD_UNKNOWN',
          params: { field: 'deleted_field' }
        },
        { status: 400, statusText: 'Bad Request' }
      )
    );
    await settle(fixture);

    const alert = root.querySelector('[role=alert]');
    expect(alert?.textContent).toContain('Il filtro usa un campo che non esiste: deleted_field.');
  });

  it('shows the name of a person, not the id', async () => {
    user.set({});
    const { fixture, http, root } = await mount();
    viewsRequests(http).forEach((r) => r.flush([]));
    const row = { ...item('t1', 'u1', 'Mia'), data: { name: 'Mia', agent: 'u2' } };
    const object = { ...taskType(), fields: [field('name'), field('agent', 'USER')] };
    queryRequests(http).forEach((r) => r.flush({ ...response([row]), object }));
    await settle(fixture);
    http.expectOne((r) => r.url.endsWith('/api/users/options')).flush([{ id: 'u2', name: 'Luca Neri', active: true }]);
    await settle(fixture);

    expect(root.querySelector('tbody')?.textContent).toContain('Luca Neri');
  });

  it('with own-only scope the trash hides restore and purge on records owned by someone else', async () => {
    user.set({ userId: 'u1', permissions: { task: { read: true, write: true, execute: false, scope: 'OWN' } } });
    const { fixture, http, root } = await mount();
    viewsRequests(http).forEach((r) => r.flush([]));
    queryRequests(http).forEach((r) => r.flush(response()));
    await settle(fixture);

    const trashButton = [...root.querySelectorAll('button')].find((b) => b.textContent?.includes('Cestino'))!;
    trashButton.click();
    await settle(fixture);
    http
      .expectOne((r) => r.method === 'GET' && r.url.endsWith('/api/records/task/trash'))
      .flush([item('t1', 'u1', 'Mia'), item('t2', 'u2', 'Sua')]);
    await settle(fixture);

    const rows = [...root.querySelectorAll('li')];
    const mine = rows.find((li) => li.textContent?.includes('Mia'))!;
    const theirs = rows.find((li) => li.textContent?.includes('Sua'))!;
    expect(mine.textContent).toContain('Ripristina');
    expect(mine.textContent).toContain('Elimina per sempre');
    // quando è finito nel cestino, senza i secondi
    expect(mine.textContent).toMatch(/\d\d:\d\d/);
    expect(mine.textContent).not.toMatch(/:\d\d:\d\d/);
    expect(theirs.textContent).not.toContain('Ripristina');
    expect(theirs.textContent).not.toContain('Elimina per sempre');
  });

  it('with own-only scope delete is offered only when all selected records are owned', async () => {
    user.set({ userId: 'u1', permissions: { task: { read: true, write: true, execute: false, scope: 'OWN' } } });
    const { fixture, http, root } = await mount();
    viewsRequests(http).forEach((r) => r.flush([]));
    queryRequests(http).forEach((r) => r.flush(response([item('t1', 'u1', 'Mia'), item('t2', 'u2', 'Sua')])));
    await settle(fixture);
    http
      .match((r) => r.method === 'GET' && r.url.includes('/api/records/tags'))
      .forEach((r) => r.flush({}));
    await settle(fixture);

    const boxes = () => [...root.querySelectorAll('tbody input[type=checkbox]')] as HTMLInputElement[];
    expect(boxes()).toHaveLength(2);
    const deleteButton = () =>
      [...root.querySelectorAll('button')].find((b) => b.textContent?.trim() === 'Elimina');

    boxes()[0].click();
    await settle(fixture);
    expect(deleteButton()).toBeTruthy();

    boxes()[1].click();
    await settle(fixture);
    expect(deleteButton()).toBeFalsy();
  });
});
