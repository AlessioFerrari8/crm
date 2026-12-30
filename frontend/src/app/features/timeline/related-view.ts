import { formatFieldValue, optionFor } from '../../core/field-format';
import { labelOf, pluralOf } from '../../core/label';
import { FieldDef, FieldType, ObjectType } from '../../models/object-type';
import { RelatedPanel } from './timeline.models';

export interface PanelRow {
  id: string;
  title: string;
  status: string;
  details: string;
}

// un riquadro come si legge sulla scheda
export interface PanelView {
  id: string;
  objectKey: string;
  field: string;
  // "Preventivi", o "Preventivo" dove se ne crea uno
  plural: string;
  singular: string;
  icon: string | null;
  // il nome del campo, solo se un tipo cita questo record in due campi diversi
  role: string;
  count: number;
  canCreate: boolean;
  rows: PanelRow[];
}

const DATES: FieldType[] = ['DATE', 'DATETIME', 'TIMESTAMP'];

// I nomi vengono dai tipi, che nelle impostazioni si possono cambiare. Un tipo spento non ha riquadro
export function panelViews(panels: RelatedPanel[], types: ObjectType[]): PanelView[] {
  return panels.flatMap((p) => {
    const type = types.find((t) => t.key === p.objectKey);
    if (!type) return [];
    const twice = panels.filter((other) => other.objectKey === p.objectKey).length > 1;
    const states = type.fields.find((f) => f.type === 'STATUS');
    return {
      id: `${p.objectKey}.${p.field}`,
      objectKey: p.objectKey,
      field: p.field,
      plural: pluralOf(type),
      singular: labelOf(type),
      icon: type.icon,
      role: twice ? labelOf(type.fields.find((f) => f.key === p.field)) || p.fieldLabel : '',
      count: p.count,
      canCreate: p.canCreate,
      rows: p.rows.map((row) => ({
        id: row.id,
        title: row.title,
        status: states && row.status ? labelOf(optionFor(states, row.status)) || row.status : '',
        details: p.columns.map((c) => detail(type.fields.find((f) => f.key === c.key), row.values[c.key], row.title)).filter(Boolean).join(' · ')
      }))
    };
  });
}

// lo stato ha il suo posto e quello che è già nel titolo non si ripete. Una data da sola non dice di che cosa è
function detail(field: FieldDef | undefined, value: unknown, title: string): string {
  if (!field || field.type === 'STATUS' || value == null || value === '' || value === false || title.includes(String(value))) return '';
  if (value === true) return labelOf(field);
  const text = DATES.includes(field.type) ? `${labelOf(field)} ${formatFieldValue(field, value)}` : formatFieldValue(field, value);
  // un numero di telefono o una data non si spezzano a fine riga
  return text.length < 32 ? text.replace(/ /g, '\u00a0') : text;
}
