import { HttpClient } from '@angular/common/http';
import { Injectable, Service, inject } from '@angular/core';
import { Observable } from 'rxjs';

import { API_BASE_URL } from '../core/api-config';
import { FileObject } from '../models/file-object';

// Allegati: upload (multipart), lista per record, e URL di download diretto. Il download è una
// GET sull'origine API: il cookie httpOnly viaggia da solo sulla navigazione, niente CSRF (è safe).
@Service()
export class FileService {
  private readonly http = inject(HttpClient);
  private readonly base = `${API_BASE_URL}/api/files`;

  list(recordId: string): Observable<FileObject[]> {
    return this.http.get<FileObject[]>(this.base, { params: { recordId } });
  }

  upload(file: File, recordId: string | null): Observable<FileObject> {
    const form = new FormData();
    form.append('file', file);
    if (recordId) form.append('recordId', recordId);
    return this.http.post<FileObject>(this.base, form);
  }

  // condivide l'allegato nell'area clienti, o lo ritira
  setCustomerVisible(id: string, customerVisible: boolean): Observable<FileObject> {
    return this.http.patch<FileObject>(`${this.base}/${id}`, { customerVisible });
  }

  downloadUrl(id: string): string {
    return `${this.base}/${id}`;
  }
}
