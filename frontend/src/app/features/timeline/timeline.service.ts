import { HttpClient, HttpParams } from '@angular/common/http';
import { inject, Service } from '@angular/core';
import { Observable } from 'rxjs';

import { API_BASE_URL } from '../../core/api-config';
import { RelatedPanel, TimelineKind, TimelinePage, TimelineSummary } from './timeline.models';

// Quello che si legge sulla scheda di un record: la sua cronologia, il riassunto e i record che lo citano
@Service()
export class TimelineService {
  private readonly http = inject(HttpClient);
  private readonly base = `${API_BASE_URL}/api/records`;

  // senza `kinds` il server manda tutto tranne le modifiche ai campi
  page(recordId: string, kinds: TimelineKind[], limit: number, cursor: string | null = null): Observable<TimelinePage> {
    let params = new HttpParams().set('limit', limit);
    if (kinds.length > 0) params = params.set('kinds', kinds.join(','));
    if (cursor) params = params.set('cursor', cursor);
    return this.http.get<TimelinePage>(`${this.base}/${recordId}/timeline`, { params });
  }

  summary(recordId: string): Observable<TimelineSummary> {
    return this.http.get<TimelineSummary>(`${this.base}/${recordId}/summary`);
  }

  related(recordId: string): Observable<RelatedPanel[]> {
    return this.http.get<RelatedPanel[]>(`${this.base}/${recordId}/related`);
  }
}
