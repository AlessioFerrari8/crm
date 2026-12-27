import { FieldDef, ObjectType } from './../../models/object-type';
import { ToastService } from './../../services/toast.service';
import { Component, computed, effect, DestroyRef, inject, Injector, runInInjectionContext, signal, WritableSignal } from '@angular/core';
import { DynamicForm } from '../dynamic-form/dynamic-form';
import { UiButton } from '../ui/button';
import { UiDialog } from '../ui/dialog';
import { ObjectTypeService } from '../../services/object-type.service';
import { RecordsService } from '../../services/records.service';
import { Router } from '@angular/router';
import { catchError, of } from 'rxjs';
import { takeUntilDestroyed, toSignal } from '@angular/core/rxjs-interop';
import { labelOf } from '../../core/label';
import { PermissionService } from '../../core/permissions';
import { QUICK_CREATE, QuickCreateContext, QuickCreateEntry } from '../../core/quick-create';
import { Shortcuts } from '../../core/shortcuts';
import { I18nService } from '../../services/i18n';


// Pannello a due colonne delle voci di core/quick-create.ts + modal con i soli campi obbligatori
// È tutto grazie all'architettura metadata-driven: non c'è un form per modulo da scrivere,
// si filtrano i FieldDef che ci sono già
@Component({
  selector: 'app-quick-create',
  standalone: true,
  imports: [DynamicForm, UiButton, UiDialog],
  templateUrl: './quick-create.html',
  styles: ``,
})
export class QuickCreate {
  // services
  private readonly objectTypes = inject(ObjectTypeService);
  private readonly recordService = inject(RecordsService);
  private readonly toasts = inject(ToastService);
  private readonly router = inject(Router);
  private readonly destroyRef = inject(DestroyRef);
  private readonly injector = inject(Injector);
  private readonly permissions = inject(PermissionService);
  protected readonly i18n = inject(I18nService);
  protected readonly labelOf = labelOf;

  protected readonly open: WritableSignal<boolean> = signal(false);
  protected readonly selected: WritableSignal<ObjectType | null> = signal(null);
  protected readonly saving: WritableSignal<boolean> = signal(false);

  protected readonly all = toSignal(
    this.objectTypes.load().pipe(catchError(() => of<ObjectType[]>([]))),
    { initialValue: [] as ObjectType[] }
  );

  private readonly ctx: QuickCreateContext = {
    type: (key) => this.all().find((o) => o.key === key && o.enabled && this.permissions.can(key, 'write')) ?? null,
    openForm: (key) => this.selected.set(this.ctx.type(key))
  };

  protected readonly entries = computed(() =>
    QUICK_CREATE.filter((e) => e.when(this.ctx)).map((entry) => ({
      entry,
      label: entry.labelKey ? this.i18n.t(entry.labelKey) : labelOf(this.ctx.type(entry.type ?? entry.id))
    }))
  );

  // solo i campi obbligatori e visibili: il form intero lo si compila dopo, sul dettaglio
  // Un modal di creazioen veloce con 25 non è proprio veloce
  protected readonly quickFields = computed<FieldDef[]>(() =>
    (this.selected()?.fields ?? []).filter((f) => f.required && !f.hidden)
      .sort((a, b) => a.sortOrder - b.sortOrder)
  );

  constructor() {
    const shortcuts = inject(Shortcuts);
    effect((onCleanup) => {
      const offs = this.entries()
        .filter((e) => e.entry.shortcut)
        .map(({ entry }) => shortcuts.add({
          keys: entry.shortcut!,
          labelKey: entry.labelKey,
          run: () => {
            this.open.set(true);
            this.pick(entry);
          }
        }));
      onCleanup(() => offs.forEach((off) => off()));
    });
  }

  protected pick(entry: QuickCreateEntry): void {
    runInInjectionContext(this.injector, () => entry.open(this.ctx));
    if (!this.selected()) this.open.set(false);
  }

  protected close(): void {
    this.open.set(false);
    this.selected.set(null);
  }

  protected create(data: Record<string, unknown>): void {
    const obj = this.selected();
    if (!obj || this.saving()) return;
    this.saving.set(true);
    this.recordService.create(obj.key, { data })
      .pipe(takeUntilDestroyed(this.destroyRef))
      .subscribe({
        next: (created) => {
          this.saving.set(false);
          this.close();
          this.toasts.success(this.i18n.t('quick.created', { label: labelOf(obj) }));
          // si va sul dettaglio: il resto dei campi si compila lì
          this.router.navigate(['/o', obj.key, created.id]);
        },
        error: () => this.saving.set(false)
      });
  }
}
