import { HttpErrorResponse } from '@angular/common/http';
import { afterNextRender, Component, computed, DestroyRef, ElementRef, inject, Injector, output, signal } from '@angular/core';
import { takeUntilDestroyed, toObservable } from '@angular/core/rxjs-interop';
import { catchError, combineLatest, EMPTY, Observable, of, startWith, Subject, switchMap } from 'rxjs';

import { PermissionService } from '../../core/permissions';
import { UiButton } from '../../components/ui/button';
import { UiSpinner } from '../../components/ui/spinner';
import { I18nService, TranslationKey } from '../../services/i18n';
import { Choice, ChoiceList } from '../setup/choice-list';
import { ModuleTicks } from '../setup/module-ticks';
import { Invoicing, SetupAnswers, SetupProposal, toggled, Trade } from '../setup/setup.models';
import { SetupService } from '../setup/setup.service';
import { WorkQuestions } from '../setup/work-questions';

const TITLES: TranslationKey[] = ['setup.trade', 'setup.work', 'simplify.review'];

// "Semplifica il menu" per chi usa già il programma: due domande e poi tutto quello che cambia, da confermare in una volta
@Component({
  selector: 'app-simplify',
  imports: [ChoiceList, ModuleTicks, UiButton, UiSpinner, WorkQuestions],
  templateUrl: './simplify.html'
})
export class Simplify {
  protected readonly i18n = inject(I18nService);
  private readonly setup = inject(SetupService);
  private readonly permissions = inject(PermissionService);
  private readonly destroyRef = inject(DestroyRef);
  private readonly injector = inject(Injector);
  private readonly host = inject<ElementRef<HTMLElement>>(ElementRef).nativeElement;

  readonly done = output<void>();
  readonly cancel = output<void>();

  protected readonly step = signal(1);
  protected readonly title = computed(() => this.i18n.t(TITLES[this.step() - 1]));
  protected readonly trades = signal<Trade[] | null>(null);
  protected readonly choices = computed<Choice[]>(() => (this.trades() ?? []).map((t) => ({ value: t.key, label: t.name })));
  protected readonly trade = signal<string | null>(null);
  protected readonly invoicing = signal<Invoicing | null>(null);
  protected readonly stock = signal<boolean | null>(null);
  protected readonly proposal = signal<SetupProposal | null>(null);
  protected readonly on = signal<ReadonlySet<string>>(new Set());
  protected readonly chosenNames = signal<ReadonlySet<string>>(new Set());
  protected readonly renames = computed(() => (this.proposal()?.names ?? []).filter((n) => n.before.many !== n.after.many || n.before.one !== n.after.one));

  protected readonly missing = signal(false);
  protected readonly failed = signal(false);
  protected readonly busy = signal(false);
  protected readonly error = signal<string | null>(null);

  private readonly retry$ = new Subject<void>();

  constructor() {
    combineLatest([this.retry$.pipe(startWith(undefined)), toObservable(this.i18n.lang)])
      .pipe(
        switchMap(() => this.setup.status().pipe(catchError(() => of(null)))),
        takeUntilDestroyed()
      )
      .subscribe((status) => {
        this.failed.set(!status);
        if (!status) return;
        this.trades.set(status.trades);
        this.trade.update((t) => t ?? status.trade);
        // chi ha già scelto il mestiere ha già risposto: le risposte si leggono da quello che è acceso
        if (status.trade) {
          this.invoicing.update((v) => v ?? (this.permissions.moduleOn('invoices') ? 'yes' : 'no'));
          this.stock.update((v) => v ?? this.permissions.moduleOn('stock'));
        }
        this.focusQuestion();
      });
  }

  protected retry(): void {
    this.retry$.next();
  }

  protected toggleModule(key: string): void {
    this.on.set(toggled(this.on(), key, this.proposal()!.modules));
  }

  protected toggleName(type: string): void {
    const next = new Set(this.chosenNames());
    if (next.has(type)) next.delete(type);
    else next.add(type);
    this.chosenNames.set(next);
  }

  protected back(): void {
    this.go(this.step() - 1);
  }

  protected next(event: Event): void {
    event.preventDefault();
    if (this.busy()) return;
    this.missing.set(!this.trade());
    if (this.missing()) return;
    if (this.step() === 1) this.go(2);
    else if (this.step() === 2) this.review();
    else this.confirm();
  }

  private review(): void {
    this.run(this.setup.propose(this.answers()), (proposal) => {
      this.proposal.set(proposal);
      this.on.set(new Set(proposal.on));
      // i nomi di serie si prendono, quelli scelti a mano restano come sono finché non si spuntano
      this.chosenNames.set(new Set(this.renames().filter((n) => !n.custom).map((n) => n.type)));
      this.go(3);
    });
  }

  private confirm(): void {
    const names = [...this.chosenNames()];
    this.run(
      this.setup.simplify({ ...this.answers(), modules: [...this.on()], names: names.length > 0, ...(names.length > 0 ? { renameTypes: names } : {}) }),
      () => this.done.emit()
    );
  }

  private answers(): SetupAnswers {
    const invoicing = this.invoicing();
    const stock = this.stock();
    return { trade: this.trade()!, ...(invoicing ? { invoicing } : {}), ...(stock === null ? {} : { stock }) };
  }

  private go(step: number): void {
    this.error.set(null);
    this.step.set(step);
    this.focusQuestion();
  }

  private run<T>(call: Observable<T>, done: (result: T) => void): void {
    this.busy.set(true);
    this.error.set(null);
    call
      .pipe(
        catchError((err: unknown) => {
          this.busy.set(false);
          this.error.set((err instanceof HttpErrorResponse && err.error?.message) || this.i18n.t('setup.failed'));
          return EMPTY;
        }),
        takeUntilDestroyed(this.destroyRef)
      )
      .subscribe((result) => {
        this.busy.set(false);
        done(result);
      });
  }

  private focusQuestion(): void {
    afterNextRender(
      () => {
        const heading = this.host.querySelector('h2');
        heading?.focus({ preventScroll: true });
        heading?.scrollIntoView({ block: 'center' });
      },
      { injector: this.injector }
    );
  }
}
