import { HttpClient } from '@angular/common/http';
import { inject, Service, signal } from '@angular/core';
import { Observable, tap } from 'rxjs';

import { API_BASE_URL } from '../../core/api-config';

// Forma di ActivityDto.java: quello che si manda per creare un'attività o, con i soli campi da cambiare, per modificarla
export interface ActivityDto {
  kind?: string;
  direction?: 'in' | 'out';
  channel?: string;
  subject?: string;
  body?: string;
  occurredAt?: string;
  durationMin?: number;
  outcome?: 'answered' | 'no_answer' | 'call_back' | 'done';
  recordIds?: string[];
  eventId?: string;
  nextTask?: { title: string; dueDate: string };
}

// Forma di ActivityView.java
export interface ActivityView {
  id: string;
  kind: string;
  direction: string | null;
  channel: string | null;
  subject: string | null;
  body: string | null;
  occurredAt: string;
  durationMin: number | null;
  outcome: string | null;
  status: string;
  source: string;
  authorId: string | null;
  author: string | null;
  eventId: string | null;
  records: { id: string; objectKey: string; title: string; role: string }[];
  files: unknown[];
  createdAt: string;
  updatedAt: string;
  canEdit: boolean;
  nextTaskId: string | null;
}

// Le attività su /api/activities. `changed` cresce a ogni scrittura riuscita: la cronologia aperta lo guarda per
// ricaricarsi. Versione minima del telefono, in attesa di quella dello schermo.
@Service()
export class ActivitiesService {
  private readonly http = inject(HttpClient);
  private readonly base = `${API_BASE_URL}/api/activities`;

  readonly changed = signal(0);

  get(id: string): Observable<ActivityView> {
    return this.http.get<ActivityView>(`${this.base}/${id}`);
  }

  create(dto: ActivityDto): Observable<ActivityView> {
    return this.http.post<ActivityView>(this.base, dto).pipe(tap(() => this.changed.update((n) => n + 1)));
  }

  update(id: string, dto: ActivityDto): Observable<ActivityView> {
    return this.http.patch<ActivityView>(`${this.base}/${id}`, dto).pipe(tap(() => this.changed.update((n) => n + 1)));
  }

  remove(id: string): Observable<void> {
    return this.http.delete<void>(`${this.base}/${id}`).pipe(tap(() => this.changed.update((n) => n + 1)));
  }
}
