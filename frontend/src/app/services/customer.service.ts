import { HttpClient, HttpParams } from '@angular/common/http';
import { inject, Service } from '@angular/core';
import { catchError, forkJoin, map, Observable, of } from 'rxjs';

import { API_BASE_URL } from '../core/api-config';
import { Customer, CustomerKind, CustomerPage, SimilarCustomer } from '../models/customer';
import { RecordsService } from './records.service';

@Service()
export class CustomerService {
  private readonly http = inject(HttpClient);
  private readonly records = inject(RecordsService);
  private readonly base = `${API_BASE_URL}/api/customers`;

  list(q: string, kind: CustomerKind, cursor: string | null = null, limit = 50): Observable<CustomerPage> {
    let params = new HttpParams().set('kind', kind).set('limit', limit);
    if (q) params = params.set('q', q);
    if (cursor) params = params.set('cursor', cursor);
    return this.http.get<CustomerPage>(this.base, { params });
  }

  // per scegliere un cliente. Un server più vecchio non ha l'elenco unico: si cerca nei due tipi
  search(q: string): Observable<Customer[]> {
    return this.list(q, 'all', null, 8).pipe(
      map((page) => page.items),
      catchError(() => forkJoin(['company', 'contact'].map((key) => this.searchIn(key, q))).pipe(map((lists) => lists.flat())))
    );
  }

  // chi c'è già con questi dati. Un errore non deve disturbare chi sta scrivendo
  similar(data: { email?: string; phone?: string; vat?: string; name?: string }, excludeId: string | null): Observable<SimilarCustomer[]> {
    const params = new HttpParams({ fromObject: excludeId ? { ...data, excludeId } : data });
    return this.http.get<SimilarCustomer[]>(`${this.base}/similar`, { params }).pipe(catchError(() => of([])));
  }

  private searchIn(key: string, q: string): Observable<Customer[]> {
    return this.records.query(key, { q, pageSize: 5 }).pipe(
      map((r) => r.items.map((i) => ({ id: i.id, objectKey: key, title: i.title }))),
      catchError(() => of([]))
    );
  }
}
