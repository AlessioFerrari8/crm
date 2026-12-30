import { Component, computed, DestroyRef, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { Router, RouterLink } from '@angular/router';
import { firstValueFrom } from 'rxjs';

import { UiSpinner } from '../../components/ui/spinner';
import { formatCurrency } from '../../core/field-format';
import { currentLocale, I18nService, TranslationKey } from '../../services/i18n';
import { ObjectTypeService } from '../../services/object-type.service';
import { QuickCreateService } from '../../services/quick-create.service';
import { RecordsService } from '../../services/records.service';
import { completionChange, Completions } from './completions';
import { todayListLink } from './today-link';
import { TodayRows } from './today-rows';
import { belowMoney, greetingKey, longDate, mainBlocks } from './today-view';
import { TodayItem, TodayResponse } from './today.models';
import { TodayService } from './today.service';

const HIDDEN_STEPS = 'today.firstStepsHidden';
// si nascondono uno per uno, e lo ricorda il server
const SETUP_STEPS = ['setup', 'simplify'];

@Component({
  selector: 'app-today',
  imports: [RouterLink, UiSpinner, TodayRows],
  templateUrl: './today.html'
})
export class Today {
  protected readonly i18n = inject(I18nService);
  protected readonly router = inject(Router);
  private readonly api = inject(TodayService);
  private readonly records = inject(RecordsService);
  private readonly quick = inject(QuickCreateService);
  private readonly destroyRef = inject(DestroyRef);

  protected readonly data = signal<TodayResponse | null>(null);
  protected readonly failed = signal(false);
  private readonly stepsHidden = signal(localStorage.getItem(HIDDEN_STEPS) === 'true');
  protected readonly money = formatCurrency;
  protected readonly listLink = todayListLink;
  protected readonly belowMoney = belowMoney;

  protected readonly main = computed(() => mainBlocks(this.data()?.blocks ?? []));
  protected readonly upcoming = computed(() => this.data()?.blocks.find((b) => b.key === 'upcoming') ?? null);
  // i pulsanti "nuovo" offerti a pagina vuota, solo per quello che si può creare
  protected readonly creatable = computed(() =>
    ['contact', 'quote', 'task'].filter((key) => this.data()?.canCreate.includes(key))
  );

  protected readonly steps = computed(() => (this.data()?.firstSteps ?? []).filter((s) => !this.stepsHidden() || this.isSetup(s.key)));
  protected readonly canHideSteps = computed(() => this.steps().some((s) => !this.isSetup(s.key)));

  protected readonly greeting = computed(() => {
    const name = this.data()?.greetingName;
    const hello = this.i18n.t(greetingKey(new Date().getHours()));
    return name ? `${hello} ${name}` : hello;
  });

  protected readonly date = computed(() => {
    this.i18n.lang();
    const date = this.data()?.date;
    return date ? longDate(date, currentLocale()) : '';
  });

  protected readonly completions = new Completions(
    (item, closed) => firstValueFrom(this.records.update(item.objectKey, item.id, completionChange(item, closed))),
    (item, idle) => this.drop(item, idle)
  );

  constructor() {
    inject(ObjectTypeService).load().pipe(takeUntilDestroyed()).subscribe();
    this.destroyRef.onDestroy(() => this.completions.dispose());
    this.load();
  }

  protected load(): void {
    this.failed.set(false);
    this.api.today().pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: (data) => this.data.set(data),
      error: () => this.failed.set(true)
    });
  }

  // il modulo breve resta sopra questa pagina, che dopo il salvataggio si rilegge
  protected create(form: string): void {
    this.quick.open({ form, done: () => this.load() });
  }

  protected blockTitle(key: string): string {
    return this.i18n.t(`today.block.${key}` as TranslationKey);
  }

  protected newLabel(key: string): string {
    return this.i18n.t(`today.new.${key}` as TranslationKey);
  }

  protected stepLabel(key: string): string {
    return this.i18n.t(`today.step.${key}` as TranslationKey);
  }

  protected isSetup(key: string): boolean {
    return SETUP_STEPS.includes(key);
  }

  protected hideStep(key: string): void {
    this.api
      .hideStep(key)
      .pipe(takeUntilDestroyed(this.destroyRef))
      .subscribe(() => this.data.update((data) => data && { ...data, firstSteps: (data.firstSteps ?? []).filter((s) => s.key !== key) }));
  }

  protected hideSteps(): void {
    localStorage.setItem(HIDDEN_STEPS, 'true');
    this.stepsHidden.set(true);
  }

  // la riga chiusa esce; quando non ce ne sono altre in attesa si rilegge per far salire le successive
  private drop(item: TodayItem, idle: boolean): void {
    this.data.update((data) => data && {
      ...data,
      blocks: data.blocks
        .map((b) => b.items.some((i) => i.id === item.id)
          ? { ...b, total: b.total - 1, items: b.items.filter((i) => i.id !== item.id) }
          : b)
        .filter((b) => b.total > 0)
    });
    if (idle && !this.destroyRef.destroyed) this.load();
  }
}
