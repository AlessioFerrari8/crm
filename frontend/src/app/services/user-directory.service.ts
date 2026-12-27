import { HttpClient } from '@angular/common/http';
import { inject, Service, signal, WritableSignal } from '@angular/core';
import { catchError, map, Observable, of } from 'rxjs';

import { API_BASE_URL } from '../core/api-config';
import { PersonOption } from '../models/person-option';
import { AdminService } from './admin.service';

// Le persone dell'azienda, per scegliere un proprietario o mostrare un nome al posto di un id
@Service()
export class UserDirectory {
  private readonly http = inject(HttpClient);
  private readonly admin = inject(AdminService);

  private readonly _users: WritableSignal<PersonOption[] | null> = signal(null);
  // null finché non si caricano, o se chi guarda non le può leggere
  readonly users = this._users.asReadonly();

  private loading = false;

  // rilegge l'elenco; due chiamate insieme fanno una sola richiesta
  load(): void {
    if (this.loading) return;
    this.loading = true;
    this.fetch().subscribe((users) => {
      this.loading = false;
      this._users.set(users);
    });
  }

  nameOf(id: string): string | null {
    return this._users()?.find((u) => u.id === id)?.name ?? null;
  }

  private fetch(): Observable<PersonOption[] | null> {
    return this.http.get<PersonOption[]>(`${API_BASE_URL}/api/users/options`).pipe(
      // un server più vecchio ha solo l'elenco completo, che chiede il permesso "user"
      catchError(() => this.admin.listUsers().pipe(map((list) => list.map((u) => ({ id: u.id, name: u.name || u.email, active: u.isActive }))))),
      catchError(() => of(null))
    );
  }
}
