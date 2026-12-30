import { Component, computed, DestroyRef, effect, inject, Injector, runInInjectionContext, signal, WritableSignal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { Title } from '@angular/platform-browser';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { finalize } from 'rxjs';

import { Drawer } from '../../components/drawer/drawer';
import { DynamicForm } from '../../components/dynamic-form/dynamic-form';
import { TagPicker } from '../../components/tag-picker/tag-picker';
import { UiEmpty } from '../../components/ui/empty';
import { MenuItem, UiMenu } from '../../components/ui/menu';
import { UiButton } from '../../components/ui/button';
import { UiUserPicker } from '../../components/ui/user-picker';
import { pageTitle } from '../../core/brand';
import { relationTitle } from '../../core/field-format';
import { labelOf, pluralOf } from '../../core/label';
import { RECORD_ACTIONS, RecordAction } from '../../core/record-actions';
import { RECORD_BLOCKS } from '../../core/record-blocks';
import { RecordContext } from '../../core/record-context';
import { Shortcuts } from '../../core/shortcuts';
import { ComposerState } from '../../features/timeline/composer-state';
import { RecordSummary } from '../../features/timeline/summary';
import { RecordRef } from '../../models/customer';
import { I18nService } from '../../services/i18n';
import { QuickCreateService } from '../../services/quick-create.service';
import { ToastService } from '../../services/toast.service';
import { RecordBlockOutlet } from './record-block-outlet';

// La scheda di un record: testata con le azioni, poi i blocchi. Sezioni e pulsanti si aggiungono nei registri
// core/record-blocks.ts e core/record-actions.ts, non qui
@Component({
  selector: 'app-record-detail',
  standalone: true,
  imports: [RouterLink, Drawer, DynamicForm, UiButton, UiEmpty, UiMenu, UiUserPicker, TagPicker, RecordBlockOutlet, RecordSummary],
  providers: [RecordContext, ComposerState],
  templateUrl: './record-detail.html'
})
export class RecordDetail {
  protected readonly i18n = inject(I18nService);
  protected readonly labelOf = labelOf;
  protected readonly pluralOf = pluralOf;
  protected readonly ctx = inject(RecordContext);
  private readonly toasts = inject(ToastService);
  private readonly injector = inject(Injector);
  private readonly destroyRef = inject(DestroyRef);

  protected readonly submitting: WritableSignal<boolean> = signal(false);
  // id dell'azione in corso: una alla volta
  protected readonly running: WritableSignal<string | null> = signal(null);

  protected readonly actions = computed(() => RECORD_ACTIONS.filter((a) => a.when(this.ctx)));
  protected readonly primary = computed(() => this.actions().find((a) => a.kind === 'primary') ?? null);
  // in vista: Modifica e il passo successivo. Il resto sta in "Altro", con Elimina in fondo
  protected readonly shown = computed(() => [...this.actions().filter((a) => a.kind === 'secondary'), this.primary()].filter((a) => a !== null));
  protected readonly others = computed<MenuItem[]>(() => {
    const rest = this.actions().filter((a) => !this.shown().includes(a));
    return [...rest.filter((a) => a.kind !== 'danger'), ...rest.filter((a) => a.kind === 'danger')].map((a) => ({
      label: this.i18n.t(a.labelKey),
      icon: a.icon,
      danger: a.kind === 'danger',
      disabled: this.running() !== null,
      run: () => this.run(a)
    }));
  });

  private readonly blocks = computed(() => RECORD_BLOCKS.filter((b) => b.when(this.ctx)).sort((a, b) => a.order - b.order));
  // un blocco largo divide la colonna principale: quelli prima stanno accanto ai blocchi di lato, gli altri sotto
  private readonly inMain = computed(() => this.blocks().filter((b) => b.area === 'main'));
  private readonly split = computed(() => this.inMain().findIndex((b) => b.wide));
  protected readonly main = computed(() => (this.split() < 0 ? this.inMain() : this.inMain().slice(0, this.split())));
  protected readonly below = computed(() => (this.split() < 0 ? [] : this.inMain().slice(this.split())));
  protected readonly aside = computed(() => this.blocks().filter((b) => b.area === 'aside'));

  protected readonly statusField = computed(() => this.ctx.type()?.fields.find((f) => f.type === 'STATUS') ?? null);
  protected readonly statusLabel = computed(() => {
    const status = this.ctx.record()?.status;
    if (!status) return this.i18n.t('board.noStatus');
    return labelOf(this.statusField()?.options?.find((o) => o.value === status)) || status;
  });
  // "superato" lo mette solo la revisione
  protected readonly statusItems = computed<MenuItem[]>(() =>
    (this.statusField()?.options ?? [])
      .filter((o) => o.value !== 'superseded')
      .map((o) => ({ label: labelOf(o), checked: o.value === this.ctx.record()?.status, run: () => this.setStatus(o.value) }))
  );

  protected readonly editData = computed(() => {
    const rec = this.ctx.record();
    const status = this.statusField();
    return status ? { ...rec?.data, [status.key]: rec?.status } : { ...rec?.data };
  });

  constructor() {
    const title = inject(Title);
    const shortcuts = inject(Shortcuts);
    // i tasti delle azioni valgono finché il record li offre
    effect((onCleanup) => {
      const offs = this.actions()
        .filter((a) => a.shortcut)
        .map((a) => shortcuts.add({ keys: a.shortcut!, labelKey: a.labelKey, run: () => this.run(a) }));
      onCleanup(() => offs.forEach((off) => off()));
    });
    // titolo della tab del browser: il titolo del record corrente
    effect(() => {
      const t = this.ctx.record()?.title;
      if (t) title.setTitle(pageTitle(t));
    });
    // "+ Nuovo" da qui parte col cliente già scritto
    const quick = inject(QuickCreateService);
    effect(() => quick.customer.set(this.customer()));
    this.destroyRef.onDestroy(() => quick.customer.set(null));
    // passando da un record all'altro (duplica, collegamenti) Angular riusa il componente
    inject(ActivatedRoute)
      .paramMap.pipe(takeUntilDestroyed())
      .subscribe((p) => this.ctx.open(p.get('objectKey') ?? '', p.get('id') ?? ''));
  }

  protected run(action: RecordAction): void {
    if (this.running()) return;
    const work = runInInjectionContext(this.injector, () => action.run(this.ctx));
    if (!work) return;
    this.running.set(action.id);
    // l'errore l'ha già mostrato errorToastInterceptor
    work.pipe(finalize(() => this.running.set(null)), takeUntilDestroyed(this.destroyRef)).subscribe({ error: () => undefined });
  }

  protected saveEdit(data: Record<string, unknown>): void {
    this.submitting.set(true);
    this.ctx
      .patch(data)
      .pipe(takeUntilDestroyed(this.destroyRef))
      .subscribe({
        next: () => {
          this.submitting.set(false);
          this.ctx.editing.set(false);
          this.toasts.success(this.i18n.t('detail.toast.saved'));
        },
        error: () => this.submitting.set(false)
      });
  }

  private customer(): RecordRef | null {
    const rec = this.ctx.record();
    if (!rec) return null;
    const objectKey = this.ctx.objectKey();
    if (objectKey === 'company' || objectKey === 'contact') return { id: rec.id, objectKey, title: rec.title };
    for (const key of ['company', 'contact']) {
      const id = rec.data[key];
      if (typeof id === 'string' && id) return { id, objectKey: key, title: relationTitle(id) };
    }
    return null;
  }

  private setStatus(value: string): void {
    const field = this.statusField();
    if (!field || value === this.ctx.record()?.status) return;
    this.ctx.patch({ [field.key]: value }).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({ error: () => undefined });
  }

  // il backend comunque ignora ownerId arbitrari sotto scope OWN
  protected setOwner(userId: string | null): void {
    if (!userId) return;
    this.ctx.patch({}, { ownerId: userId }).pipe(takeUntilDestroyed(this.destroyRef)).subscribe();
  }
}
