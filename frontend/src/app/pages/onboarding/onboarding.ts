import { HttpErrorResponse } from '@angular/common/http';
import { afterNextRender, ApplicationRef, Component, computed, DestroyRef, ElementRef, inject, Injector, signal } from '@angular/core';
import { takeUntilDestroyed, toObservable } from '@angular/core/rxjs-interop';
import { Router, RouterLink } from '@angular/router';
import { catchError, EMPTY, map, Observable, of, startWith, Subject, switchMap } from 'rxjs';

import { UiButton } from '../../components/ui/button';
import { UiCard } from '../../components/ui/card';
import { AppLogo } from '../../components/ui/logo';
import { passwordValid, UiPasswordRules } from '../../components/ui/password-rules';
import { UiSpinner } from '../../components/ui/spinner';
import { APP_NAME } from '../../core/brand';
import { errorKey } from '../../core/error-message';
import { Choice, ChoiceList } from '../../features/setup/choice-list';
import { ModuleTicks } from '../../features/setup/module-ticks';
import {
  editsOf, invoiceNumber, normalizeVat, parseLastInvoice, SetupAnswers, SetupProposal, SetupStatus, toggled, withEdits
} from '../../features/setup/setup.models';
import { SetupService } from '../../features/setup/setup.service';
import { WorkQuestions } from '../../features/setup/work-questions';
import { AuthService } from '../../services/auth.service';
import { I18nService, TranslationKey } from '../../services/i18n';
import { clearDraft, CompanyDraft, draftFor, readDraft, SetupDraft, Start, Step, writeDraft } from './setup-draft';

const TITLES: Record<Step, TranslationKey> = {
  1: 'setup.account', 2: 'setup.company', 3: 'setup.trade', 4: 'setup.work', 5: 'setup.start'
};
const NO_COMPANY: CompanyDraft = { name: '', vatNumber: '', city: '', regime: 'unknown' };

// La configurazione guidata: cinque domande, una per volta. L'account si crea alla prima, l'azienda si salva alla seconda,
// il resto tutto insieme alla fine
@Component({
  selector: 'app-onboarding',
  imports: [AppLogo, ChoiceList, ModuleTicks, RouterLink, UiButton, UiCard, UiPasswordRules, UiSpinner, WorkQuestions],
  templateUrl: './onboarding.html'
})
export class Onboarding {
  protected readonly i18n = inject(I18nService);
  protected readonly auth = inject(AuthService);
  private readonly setup = inject(SetupService);
  private readonly router = inject(Router);
  private readonly destroyRef = inject(DestroyRef);
  private readonly injector = inject(Injector);
  private readonly app = inject(ApplicationRef);
  private readonly host = inject<ElementRef<HTMLElement>>(ElementRef).nativeElement;

  protected readonly appName = APP_NAME;

  protected readonly draft = signal<SetupDraft>(readDraft());
  protected readonly step = computed(() => this.draft().step);
  protected readonly title = computed(() => this.i18n.t(TITLES[this.step()]));
  protected readonly company = computed(() => this.draft().company ?? NO_COMPANY);
  protected readonly password = signal('');
  protected readonly token = signal('');
  protected readonly tokenRequired = signal(false);

  // null finché non è arrivato
  protected readonly status = signal<SetupStatus | null>(null);
  protected readonly statusFailed = signal(false);
  protected readonly proposal = signal<SetupProposal | null>(null);
  protected readonly proposalFailed = signal(false);

  // gli errori sotto i campi compaiono dopo il primo tentativo di andare avanti
  protected readonly tried = signal(false);
  protected readonly busy = signal(false);
  protected readonly error = signal<string | null>(null);

  private readonly retry$ = new Subject<void>();

  protected readonly problems = computed<Partial<Record<string, TranslationKey>>>(() => {
    const d = this.draft();
    const found: Partial<Record<string, TranslationKey>> = {};
    if (d.step === 1 && !this.auth.user()) {
      if (!d.name.trim()) found['name'] = 'setup.nameMissing';
      if (!/^\S+@\S+\.\S+$/.test(d.email.trim())) found['email'] = 'login.emailInvalid';
      if (!passwordValid(this.password())) found['password'] = 'setup.passwordWeak';
      if (this.tokenRequired() && !this.token().trim()) found['token'] = 'setup.tokenMissing';
    }
    if (d.step === 2) {
      if (!this.company().name.trim()) found['company'] = 'setup.companyMissing';
      if (this.company().vatNumber.trim() && !normalizeVat(this.company().vatNumber)) found['vat'] = 'setup.vatWrong';
    }
    if (d.step === 3 && !d.trade) found['trade'] = 'setup.tradeMissing';
    if (d.step === 4 && this.asksLastInvoice() && parseLastInvoice(d.lastInvoice) === undefined) found['lastInvoice'] = 'setup.lastInvoiceWrong';
    if (d.step === 5 && !d.start) found['start'] = 'setup.startMissing';
    return found;
  });
  protected readonly shown = computed(() => (this.tried() ? this.problems() : {}));

  protected readonly trades = computed<Choice[]>(() => (this.status()?.trades ?? []).map((t) => ({ value: t.key, label: t.name })));
  protected readonly starts = computed<Choice[]>(() => {
    const choice = (value: Start) => ({ value, label: this.i18n.t(`setup.start.${value}`), about: this.i18n.t(`setup.start.${value}About`) });
    return [choice('customers'), ...(this.status()?.sampleData ? [choice('sample')] : []), choice('empty')];
  });

  protected readonly on = computed<ReadonlySet<string>>(() => {
    const proposal = this.proposal();
    return proposal ? withEdits(proposal, this.draft().edits) : new Set<string>();
  });

  protected readonly namesOn = computed(() => (this.proposal()?.modules ?? []).filter((m) => this.on().has(m.key)).map((m) => m.name).join(', '));

  // si chiede solo a chi fa le fatture da qui e non ne ha ancora fatta nessuna. Anche se l'elenco non è arrivato:
  // chi non vede la domanda ripartirebbe dal numero 1
  protected readonly asksLastInvoice = computed(
    () =>
      this.draft().invoicing === 'yes' && (!this.proposal() || this.on().has('invoices')) && this.status()?.invoiceNumbering.lastUsed === null
  );
  protected readonly nextInvoice = computed(() => {
    const last = parseLastInvoice(this.draft().lastInvoice);
    const example = this.status()?.invoiceNumbering.example;
    return example && last !== undefined ? this.i18n.t('setup.nextInvoice', { number: invoiceNumber(example, last ?? 0, new Date().getFullYear()) }) : null;
  });

  // le risposte da cui dipendono i moduli proposti
  private readonly question = computed(
    () => {
      const { step, trade, invoicing, stock } = this.draft();
      return step >= 4 && trade && this.status() ? { trade, invoicing, stock, lang: this.i18n.lang() } : null;
    },
    { equal: (a, b) => JSON.stringify(a) === JSON.stringify(b) }
  );
  private readonly answered = signal<ReturnType<typeof this.question>>(null);
  // l'elenco che si vede è ancora quello delle risposte di prima: per andare avanti si aspetta quello nuovo
  protected readonly updating = computed(() => this.step() === 4 && this.question() !== this.answered());

  constructor() {
    const user = this.auth.user();
    if (user) {
      this.patch(draftFor(this.draft(), user.email));
      this.loadStatus();
    } else {
      this.patch({ step: 1 });
      this.auth
        .status()
        .pipe(catchError(() => EMPTY), takeUntilDestroyed())
        .subscribe((s) => this.tokenRequired.set(!!s.setupTokenRequired));
    }

    toObservable(this.question)
      .pipe(
        switchMap((q) => this.retry$.pipe(startWith(undefined), map(() => q))),
        switchMap((q) => (q ? this.setup.propose(this.answers()).pipe(catchError(() => of(null)), map((proposal) => ({ q, proposal }))) : EMPTY)),
        takeUntilDestroyed()
      )
      .subscribe(({ q, proposal }) => {
        this.answered.set(q);
        this.proposalFailed.set(!proposal);
        this.proposal.set(proposal);
      });
    this.focusQuestion();
  }

  protected patch(change: Partial<SetupDraft>): void {
    this.draft.update((d) => ({ ...d, ...change }));
    writeDraft(this.draft());
  }

  protected patchCompany(change: Partial<CompanyDraft>): void {
    this.patch({ company: { ...this.company(), ...change } });
  }

  protected toggleModule(key: string): void {
    const proposal = this.proposal();
    if (proposal) this.patch({ edits: editsOf(proposal, toggled(this.on(), key, proposal.modules)) });
  }

  protected retryProposal(): void {
    this.proposalFailed.set(false);
    this.retry$.next();
  }

  protected loadStatus(): void {
    this.statusFailed.set(false);
    this.setup
      .status()
      .pipe(takeUntilDestroyed(this.destroyRef))
      .subscribe({
        next: (status) => {
          this.status.set(status);
          if (!this.draft().company) this.patch({ company: this.savedCompany(status) });
          if (!this.draft().trade) this.patch({ trade: status.trade });
          this.focusQuestion();
        },
        error: () => this.statusFailed.set(true)
      });
  }

  protected back(): void {
    this.go((this.step() - 1) as Step);
  }

  protected next(event: Event): void {
    event.preventDefault();
    if (this.busy() || this.updating()) return;
    if (Object.keys(this.problems()).length > 0) {
      this.tried.set(true);
      afterNextRender(() => this.host.querySelector<HTMLElement>('[aria-invalid="true"], [data-invalid] input')?.focus(), { injector: this.injector });
      return;
    }
    switch (this.step()) {
      case 1:
        return this.auth.user() ? this.go(2) : this.createAccount();
      case 2:
        return this.run(this.setup.save({ company: this.companyAnswer() }), () => this.go(3));
      case 5:
        return this.run(this.finish(), () => this.leave());
      default:
        this.go((this.step() + 1) as Step);
    }
  }

  protected later(): void {
    this.router.navigateByUrl('/');
  }

  private createAccount(): void {
    const { name, email } = this.draft();
    // finché non si risponde alla domanda dopo, l'azienda porta il nome di chi la apre
    const account = { workspaceName: name.trim(), name: name.trim(), email: email.trim(), password: this.password() };
    this.run(this.auth.onboarding({ ...account, ...(this.tokenRequired() ? { setupToken: this.token().trim() } : {}) }), () => {
      this.password.set('');
      this.token.set('');
      this.loadStatus();
      this.go(2);
    });
  }

  // chi ricarica l'ultima domanda e finisce subito può non avere ancora la proposta, che serve per le spunte fatte a mano
  private finish(): Observable<unknown> {
    const proposal = this.proposal();
    return (proposal ? of(proposal) : this.setup.propose(this.answers())).pipe(
      switchMap((p) => {
        this.proposal.set(p);
        const last = this.asksLastInvoice() ? parseLastInvoice(this.draft().lastInvoice) : null;
        return this.setup.finish({
          ...this.answers(),
          modules: [...this.on()],
          ...(last ? { lastInvoice: last } : {}),
          ...(this.draft().start === 'sample' ? { sample: true } : {})
        });
      })
    );
  }

  private leave(): void {
    const customers = this.draft().start === 'customers';
    this.router.navigateByUrl('/').then(() => {
      clearDraft();
      if (!customers) return;
      // qui compaiono menu e barra, che rifanno la pagina aperta: ?import=1 si legge una volta sola e va dato dopo
      this.app.tick();
      this.router.navigateByUrl('/o/company?import=1');
    });
  }

  private answers(): SetupAnswers {
    const { trade, invoicing, stock } = this.draft();
    return { ...(trade ? { trade } : {}), ...(invoicing ? { invoicing } : {}), ...(stock === null ? {} : { stock }) };
  }

  private companyAnswer(): SetupAnswers['company'] {
    const { name, vatNumber, city, regime } = this.company();
    return { name: name.trim(), vatNumber: vatNumber.trim(), city: city.trim(), fiscalRegime: regime === 'unknown' ? 'RF01' : regime };
  }

  private savedCompany({ company }: SetupStatus): CompanyDraft {
    // il nome messo insieme all'account non l'ha scelto nessuno
    if (company.name === this.auth.user()?.name && !company.vatNumber && !company.city) return NO_COMPANY;
    return {
      name: company.name,
      vatNumber: company.vatNumber ?? '',
      city: company.city ?? '',
      regime: company.fiscalRegime === 'RF01' || company.fiscalRegime === 'RF19' ? company.fiscalRegime : 'unknown'
    };
  }

  private go(step: Step): void {
    this.tried.set(false);
    this.error.set(null);
    this.patch({ step });
    this.focusQuestion();
  }

  private run(call: Observable<unknown>, done: () => void): void {
    this.busy.set(true);
    this.error.set(null);
    call.pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: () => {
        this.busy.set(false);
        done();
      },
      error: (err: unknown) => {
        this.busy.set(false);
        if (err instanceof HttpErrorResponse && err.error?.code === 'SETUP_DONE') {
          this.auth.load().subscribe(() => this.leave());
          return;
        }
        const refused = err instanceof HttpErrorResponse && err.status === 403 && this.step() === 1;
        const key = refused ? 'setup.tokenWrong' : errorKey(err);
        const message = err instanceof HttpErrorResponse ? err.error?.message : null;
        this.error.set(key ? this.i18n.t(key) : (message ?? this.i18n.t('setup.failed')));
      }
    });
  }

  // Sul telefono va al titolo, per non aprire la tastiera sopra la domanda
  private focusQuestion(): void {
    afterNextRender(
      () => {
        const touch = matchMedia('(pointer: coarse)').matches;
        const field = this.host.querySelector<HTMLElement>('form input:checked, form input:not([disabled])');
        (touch || !field ? this.host.querySelector('h1') : field)?.focus();
      },
      { injector: this.injector }
    );
  }
}
