import { HttpClient } from '@angular/common/http';
import { inject, Service } from '@angular/core';
import { catchError, forkJoin, map, Observable, of, switchMap } from 'rxjs';

import { API_BASE_URL } from '../../core/api-config';
import { AuthService } from '../../services/auth.service';
import { ObjectTypeService } from '../../services/object-type.service';
import { AppModule, ModuleChange } from './modules.models';

// una riga di GET /api/numbering
export interface InvoiceNumbering {
  type: string;
  lastUsed: number | null;
  next: number;
  example: string;
}

@Service()
export class ModulesService {
  private readonly http = inject(HttpClient);
  private readonly auth = inject(AuthService);
  private readonly objectTypes = inject(ObjectTypeService);
  private readonly base = `${API_BASE_URL}/api/modules`;

  list(): Observable<AppModule[]> {
    return this.http.get<AppModule[]>(this.base);
  }

  // undefined se le fatture non sono numerate dal programma
  invoiceNumbering(): Observable<InvoiceNumbering | undefined> {
    return this.http.get<InvoiceNumbering[]>(`${API_BASE_URL}/api/numbering`).pipe(map((all) => all.find((n) => n.type === 'invoice')));
  }

  startInvoices(next: number): Observable<InvoiceNumbering> {
    return this.http.put<InvoiceNumbering>(`${API_BASE_URL}/api/numbering/invoice`, { next });
  }

  // spegnendo si spengono anche i moduli che ne hanno bisogno: chi chiama li ha già mostrati
  set(key: string, enabled: boolean): Observable<ModuleChange> {
    return this.http.put<ModuleChange>(`${this.base}/${key}`, { enabled, cascade: !enabled }).pipe(this.follow());
  }

  undo(undoToken: string): Observable<ModuleChange> {
    return this.http.post<ModuleChange>(`${this.base}/undo`, { undoToken }).pipe(this.follow());
  }

  // un tipo creato dall'azienda si accende e si spegne da solo
  setType(key: string, isEnabled: boolean): Observable<unknown> {
    return this.objectTypes.update(key, { isEnabled }).pipe(this.follow());
  }

  // menu, ricerca e "+ Nuovo" seguono subito il cambiamento
  private follow<T>() {
    return switchMap((result: T) =>
      forkJoin([this.auth.load(), this.objectTypes.load().pipe(catchError(() => of(null)))]).pipe(map(() => result))
    );
  }
}
