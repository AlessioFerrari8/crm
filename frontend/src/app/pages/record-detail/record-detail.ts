import { Component, computed, DestroyRef, effect, inject, Injector, runInInjectionContext, signal, WritableSignal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { Title } from '@angular/platform-browser';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { finalize } from 'rxjs';

import { Drawer } from '../../components/drawer/drawer';
import { DynamicForm } from '../../components/dynamic-form/dynamic-form';
import { TagPicker } from '../../components/tag-picker/tag-picker';
import { ButtonVariant, UiButton } from '../../components/ui/button';
import { UiSpinner } from '../../components/ui/spinner';
import { UiUserPicker } from '../../components/ui/user-picker';
import { pageTitle } from '../../core/brand';
import { labelOf, pluralOf } from '../../core/label';
import { RECORD_ACTIONS, RecordAction } from '../../core/record-actions';
import { RECORD_BLOCKS } from '../../core/record-blocks';
import { RecordContext } from '../../core/record-context';
import { Shortcuts } from '../../core/shortcuts';
import { I18nService } from '../../services/i18n';
import { ToastService } from '../../services/toast.service';
import { RecordBlockOutlet } from './record-block-outlet';

// La scheda di un record: testata con le azioni, poi i blocchi. Sezioni e pulsanti si aggiungono nei registri
// core/record-blocks.ts e core/record-actions.ts, non qui
@Component({
  selector: 'app-record-detail',
  standalone: true,
  imports: [RouterLink, Drawer, DynamicForm, UiButton, UiSpinner, UiUserPicker, TagPicker, RecordBlockOutlet],
  providers: [RecordContext],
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

  protected readonly variantOf: Record<RecordAction['kind'], ButtonVariant> = {
    primary: 'accent',
    secondary: 'ghost',
    menu: 'ghost',
    danger: 'danger'
  };

  protected readonly submitting: WritableSignal<boolean> = signal(false);
  // id dell'azione in corso: una alla volta
  protected readonly running: WritableSignal<string | null> = signal(null);

  protected readonly actions = computed(() => RECORD_ACTIONS.filter((a) => a.when(this.ctx)));
  protected readonly blocks = computed(() => RECORD_BLOCKS.filter((b) => b.when(this.ctx)).sort((a, b) => a.order - b.order));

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

  // il backend comunque ignora ownerId arbitrari sotto scope OWN
  protected setOwner(userId: string | null): void {
    if (!userId) return;
    this.ctx.patch({}, { ownerId: userId }).pipe(takeUntilDestroyed(this.destroyRef)).subscribe();
  }
}
