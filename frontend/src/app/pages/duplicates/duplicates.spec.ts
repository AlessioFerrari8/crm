import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { describe, expect, it } from 'vitest';

import { API_BASE_URL } from '../../core/api-config';
import { UserDirectory } from '../../services/user-directory.service';
import { Duplicates } from './duplicates';

describe('duplicates', () => {
  it('shows the name of a person, not the id', () => {
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting()] });
    const page = TestBed.createComponent(Duplicates).componentInstance as unknown as {
      valueOf(record: object, field: object): string;
    };
    TestBed.inject(UserDirectory).load();
    TestBed.inject(HttpTestingController).expectOne(`${API_BASE_URL}/api/users/options`).flush([{ id: 'u1', name: 'Ada Rossi', active: true }]);
    expect(page.valueOf({ data: { agent: 'u1' } }, { key: 'agent', type: 'USER' })).toBe('Ada Rossi');
  });
});
