import { Component, computed, inject } from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { catchError, map, of, switchMap } from 'rxjs';

import { pluralOf } from '../../core/label';
import { PermissionService } from '../../core/permissions';
import { I18nService, TranslationKey } from '../../services/i18n';
import { ObjectTypeService } from '../../services/object-type.service';

// Al posto di una pagina il cui modulo è spento, per chi arriva da un vecchio link
@Component({
  selector: 'app-module-off',
  imports: [RouterLink],
  template: `
    @if (name(); as name) {
      <p class="max-w-prose py-6">
        @if (settings(); as page) {
          {{ i18n.t('modules.pageOff', { name }) }}
          <a class="link" [routerLink]="page.route">{{ i18n.t(page.labelKey) }}</a>.
        } @else {
          {{ i18n.t('modules.pageOffAsk', { name }) }}
        }
      </p>
    }
  `
})
export class ModuleOff {
  protected readonly i18n = inject(I18nService);
  private readonly permissions = inject(PermissionService);
  private readonly objectTypes = inject(ObjectTypeService);
  private readonly route = inject(ActivatedRoute);

  // un tipo spento non è fra quelli già caricati
  private readonly type = toSignal(
    this.route.paramMap.pipe(
      map((params) => params.get('objectKey')),
      switchMap((key) => (key ? this.objectTypes.getByKey(key).pipe(catchError(() => of(null))) : of(null)))
    ),
    { initialValue: null }
  );

  protected readonly name = computed(() => {
    const labelKey = this.route.snapshot.data['name'] as TranslationKey | undefined;
    return labelKey ? this.i18n.t(labelKey) : pluralOf(this.type());
  });

  // dove si riaccende, per chi può farlo: un tipo del programma si può spegnere anche da solo, fra gli oggetti
  protected readonly settings = computed<{ route: string; labelKey: TranslationKey } | null>(() => {
    const type = this.type();
    if (type?.system && this.permissions.moduleOn(type.moduleKey ?? '')) {
      return this.permissions.can('page', 'write') ? { route: '/settings/objects', labelKey: 'modules.goToObjects' } : null;
    }
    return this.permissions.can('module', 'write') ? { route: '/settings/modules', labelKey: 'modules.goToModules' } : null;
  });
}
