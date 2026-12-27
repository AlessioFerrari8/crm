import { Component, inject } from '@angular/core';

import { labelOf } from '../../core/label';
import { ObjectType } from '../../models/object-type';
import { I18nService } from '../../services/i18n';
import { QuickCreateService } from '../../services/quick-create.service';
import { UiModal } from '../ui/modal';
import { QuickForm } from './quick-form';

// Le finestre del pulsante "+ Nuovo". Una sola volta, nella radice: chi vuole creare qualcosa chiama QuickCreateService
@Component({
  selector: 'app-quick-create',
  imports: [UiModal, QuickForm],
  template: `
    @if (quick.picking()) {
      <ui-modal [title]="i18n.t('quick.prompt')" (close)="quick.picking.set(false)">
        <ul class="grid grid-cols-1 sm:grid-cols-2 gap-1">
          @for (t of quick.types(); track t.id) {
            <li>
              <button type="button" class="w-full rounded-sm px-3 min-h-11 sm:min-h-9 text-left text-sm hover:bg-base-200 cursor-pointer" (click)="pick(t)">{{ labelOf(t) }}</button>
            </li>
          }
        </ul>
      </ui-modal>
    }
    @for (r of quick.requests(); track r) {
      <app-quick-form [request]="r" />
    }
  `
})
export class QuickCreate {
  protected readonly i18n = inject(I18nService);
  protected readonly quick = inject(QuickCreateService);
  protected readonly labelOf = labelOf;

  protected pick(type: ObjectType): void {
    this.quick.picking.set(false);
    this.quick.openForm(type.key);
  }
}
