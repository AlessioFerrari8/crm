import { Component, computed, input } from '@angular/core';

import { FieldCell, fieldCell } from '../../../core/field-format';
import { labelOf } from '../../../core/label';
import { RecordContext } from '../../../core/record-context';
import { FieldDef } from '../../../models/object-type';

@Component({
  selector: 'app-fields-block',
  templateUrl: './fields-block.html',
  host: { class: 'block' }
})
export class FieldsBlock {
  protected readonly labelOf = labelOf;
  readonly ctx = input.required<RecordContext>();

  protected readonly visibleFields = computed<FieldDef[]>(() =>
    (this.ctx().type()?.fields ?? []).filter((f) => !f.hidden).sort((a, b) => a.sortOrder - b.sortOrder)
  );

  // cella type-aware (badge colorati, link, testo formattato) - formatter condiviso con la record-list
  protected cell(field: FieldDef): FieldCell {
    const rec = this.ctx().record();
    if (!rec) return { kind: 'text', text: '—' };
    return fieldCell(field, field.key === 'status' ? rec.status : rec.data[field.key]);
  }
}
