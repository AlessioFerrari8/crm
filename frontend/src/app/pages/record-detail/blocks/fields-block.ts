import { Component, computed, input } from '@angular/core';

import { UiFieldValue } from '../../../components/ui/field-value';
import { labelOf } from '../../../core/label';
import { RecordContext } from '../../../core/record-context';
import { FieldDef } from '../../../models/object-type';

@Component({
  selector: 'app-fields-block',
  imports: [UiFieldValue],
  templateUrl: './fields-block.html',
  host: { class: 'block' }
})
export class FieldsBlock {
  protected readonly labelOf = labelOf;
  readonly ctx = input.required<RecordContext>();

  protected readonly visibleFields = computed<FieldDef[]>(() =>
    (this.ctx().type()?.fields ?? []).filter((f) => !f.hidden).sort((a, b) => a.sortOrder - b.sortOrder)
  );

  protected valueOf(field: FieldDef): unknown {
    const rec = this.ctx().record();
    return field.key === 'status' ? rec?.status : rec?.data[field.key];
  }
}
