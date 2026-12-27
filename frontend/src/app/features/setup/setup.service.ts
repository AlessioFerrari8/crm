import { HttpClient, HttpContext } from '@angular/common/http';
import { inject, Service, signal } from '@angular/core';
import { catchError, forkJoin, map, Observable, of, switchMap, tap } from 'rxjs';

import { API_BASE_URL } from '../../core/api-config';
import { SKIP_ERROR_TOAST } from '../../core/error-toast.interceptor';
import { AuthService } from '../../services/auth.service';
import { ObjectTypeService } from '../../services/object-type.service';
import { SetupAnswers, SetupProposal, SetupStatus, Simplified } from './setup.models';

// La configurazione guidata e "Semplifica il menu". Le chiama solo il titolare
@Service()
export class SetupService {
  private readonly http = inject(HttpClient);
  private readonly auth = inject(AuthService);
  private readonly objectTypes = inject(ObjectTypeService);
  private readonly base = `${API_BASE_URL}/api/setup`;

  private readonly last = signal<Simplified | null>(null);

  status(): Observable<SetupStatus> {
    return this.http.get<SetupStatus>(this.base);
  }

  // gli errori li mostra la pagina, accanto alla domanda
  propose(answers: SetupAnswers): Observable<SetupProposal> {
    return this.http.post<SetupProposal>(`${this.base}/proposal`, answers, this.quiet());
  }

  save(answers: SetupAnswers): Observable<SetupStatus> {
    return this.http.post<SetupStatus>(this.base, answers, this.quiet());
  }

  finish(answers: SetupAnswers): Observable<unknown> {
    return this.save(answers).pipe(switchMap(() => this.follow()));
  }

  simplify(answers: SetupAnswers): Observable<unknown> {
    return this.http.post<Simplified>(`${this.base}/simplify`, answers, this.quiet()).pipe(
      tap((done) => this.last.set(done)),
      switchMap(() => this.follow())
    );
  }

  // l'ultima volta, finché si può ancora annullare: anche per chi è andato a guardare il menu ed è tornato
  undoable(): Simplified | null {
    const last = this.last();
    return last && Date.parse(last.undoExpiresAt) > Date.now() ? last : null;
  }

  undo(undoToken: string): Observable<unknown> {
    this.last.set(null);
    return this.http.post<void>(`${this.base}/undo`, { undoToken }).pipe(switchMap(() => this.follow()));
  }

  // menu e nomi seguono subito
  private follow(): Observable<unknown> {
    return forkJoin([this.auth.load(), this.objectTypes.load().pipe(catchError(() => of(null)))]).pipe(map(() => undefined));
  }

  private quiet() {
    return { context: new HttpContext().set(SKIP_ERROR_TOAST, true) };
  }
}
