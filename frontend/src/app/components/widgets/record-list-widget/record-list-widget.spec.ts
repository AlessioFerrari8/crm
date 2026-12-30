import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { of } from 'rxjs';
import { describe, expect, it } from 'vitest';

import { API_BASE_URL } from '../../../core/api-config';
import { ObjectTypeService } from '../../../services/object-type.service';
import { RecordListWidget } from './record-list-widget';

describe('record list widget', () => {
  it('shows the name of a person, not the id', async () => {
    const type = { key: 'task', fields: [{ id: 'a', key: 'agent', type: 'USER', showInList: true }] };
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([]), { provide: ObjectTypeService, useValue: { getByKey: () => of(type) } }]
    });
    const fixture = TestBed.createComponent(RecordListWidget);
    fixture.componentRef.setInput('widget', { label: 'Attività', query: { objectKey: 'task' } });
    fixture.detectChanges();
    const http = TestBed.inject(HttpTestingController);
    http.expectOne(`${API_BASE_URL}/api/users/options`).flush([{ id: 'u1', name: 'Ada Rossi', active: true }]);
    http.expectOne((r) => r.url.includes('/api/records/task')).flush({ items: [{ id: 'r1', title: 'Chiama', data: { agent: 'u1' } }] });
    await fixture.whenStable();
    expect(fixture.nativeElement.textContent).toContain('Ada Rossi');
  });
});
