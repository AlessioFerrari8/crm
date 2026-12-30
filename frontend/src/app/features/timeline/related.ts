import { Component, computed, inject, input } from '@angular/core';
import { toObservable, toSignal } from '@angular/core/rxjs-interop';
import { Router, RouterLink, UrlTree } from '@angular/router';
import { catchError, EMPTY, switchMap } from 'rxjs';

import { MenuItem, UiMenu } from '../../components/ui/menu';
import { listLink } from '../../core/list-link';
import { IconName } from '../../core/object-icons';
import { RecordContext } from '../../core/record-context';
import { DOCUMENT_KEYS } from '../../models/document-line';
import { I18nService } from '../../services/i18n';
import { ObjectTypeService } from '../../services/object-type.service';
import { QuickCreateService } from '../../services/quick-create.service';
import { ActivitiesService } from './activities.service';
import { panelViews, PanelView } from './related-view';
import { TimelineService } from './timeline.service';

// I record che citano quello aperto, un riquadro per tipo. Quelli che ancora non ci sono si creano dal menu in fondo
@Component({
  selector: 'app-related-panels',
  imports: [RouterLink, UiMenu],
  templateUrl: './related.html',
  host: { class: 'block' }
})
export class RelatedPanels {
  protected readonly i18n = inject(I18nService);
  private readonly timeline = inject(TimelineService);
  private readonly activities = inject(ActivitiesService);
  private readonly quick = inject(QuickCreateService);
  private readonly types = inject(ObjectTypeService).objects;
  private readonly router = inject(Router);

  readonly ctx = input.required<RecordContext>();

  // si rilegge quando cambia il record o si scrive qualcosa. Se non riesce resta quello che c'è
  private readonly asked = computed(() => ({ id: this.ctx().recordId(), at: this.ctx().record()?.updatedAt, writes: this.activities.changed() }));
  private readonly answer = toSignal(toObservable(this.asked).pipe(switchMap(({ id }) => this.timeline.related(id).pipe(catchError(() => EMPTY)))), { initialValue: [] });

  private readonly views = computed(() =>
    panelViews(this.answer(), this.types() ?? []).map((p) => ({ ...p, canCreate: p.canCreate && this.quick.canOpen(p.objectKey) }))
  );
  protected readonly panels = computed(() => this.views().filter((p) => p.count > 0));
  protected readonly others = computed<MenuItem[]>(() =>
    this.views()
      .filter((p) => p.count === 0 && p.canCreate)
      .map((p) => ({ label: p.role ? `${p.singular} (${p.role})` : p.singular, icon: (p.icon ?? undefined) as IconName | undefined, run: () => this.create(p) }))
  );

  // l'elenco intero, filtrato su questo record
  protected all(p: PanelView): UrlTree {
    return this.router.parseUrl(listLink(p.objectKey, { combinator: 'and', conditions: [{ field: p.field, op: 'eq', value: this.ctx().recordId() }] }));
  }

  // un documento nasce per scriverci le righe, e ci si va. Per il resto si rimane qui
  protected create(p: PanelView): void {
    const id = this.ctx().recordId();
    const many = this.types()?.find((t) => t.key === p.objectKey)?.fields.find((f) => f.key === p.field)?.config?.['multiple'];
    const done = DOCUMENT_KEYS.includes(p.objectKey) ? undefined : () => this.activities.touch();
    this.quick.open({ form: p.objectKey, data: { [p.field]: many ? [id] : id }, done });
  }
}
