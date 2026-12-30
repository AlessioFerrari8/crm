import { HttpClient } from '@angular/common/http';
import { inject, Service, signal } from '@angular/core';
import { Observable, tap } from 'rxjs';

import { API_BASE_URL } from '../../core/api-config';
import { ActivityDto, ActivityView } from './timeline.models';

export type { ActivityDto, ActivityView } from './timeline.models';

// Chiamate, riunioni e messaggi registrati a mano
@Service()
export class ActivitiesService {
  private readonly http = inject(HttpClient);
  private readonly base = `${API_BASE_URL}/api/activities`;

  // cresce a ogni scrittura riuscita: la cronologia aperta si ricarica
  readonly changed = signal(0);

  get(id: string): Observable<ActivityView> {
    return this.http.get<ActivityView>(`${this.base}/${id}`);
  }

  create(dto: ActivityDto): Observable<ActivityView> {
    return this.http.post<ActivityView>(this.base, dto).pipe(tap(() => this.touch()));
  }

  update(id: string, dto: ActivityDto): Observable<ActivityView> {
    return this.http.patch<ActivityView>(`${this.base}/${id}`, dto).pipe(tap(() => this.touch()));
  }

  remove(id: string): Observable<void> {
    return this.http.delete<void>(`${this.base}/${id}`).pipe(tap(() => this.touch()));
  }

  // per quello che si vede nella cronologia ma si scrive altrove: note, file, ore, eventi, attività da fare
  touch(): void {
    this.changed.update((n) => n + 1);
  }
}
