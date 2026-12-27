import { HttpClient } from '@angular/common/http';
import { Service, inject } from '@angular/core';
import { Observable } from 'rxjs';

import { API_BASE_URL } from '../../core/api-config';
import { TodayBlock, TodayResponse } from './today.models';

@Service()
export class TodayService {
  private readonly http = inject(HttpClient);
  private readonly base = `${API_BASE_URL}/api/today`;

  today(): Observable<TodayResponse> {
    return this.http.get<TodayResponse>(this.base);
  }

  // per sempre, per tutti
  hideStep(key: string): Observable<void> {
    return this.http.post<void>(`${this.base}/steps/${encodeURIComponent(key)}/hide`, {});
  }

  // l'elenco intero di un blocco o di una riga dei soldi
  list(key: string): Observable<TodayBlock> {
    return this.http.get<TodayBlock>(`${this.base}/${encodeURIComponent(key)}`);
  }
}
