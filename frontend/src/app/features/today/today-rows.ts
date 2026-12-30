import { Component, inject, input, output } from '@angular/core';
import { RouterLink } from '@angular/router';

import { formatCurrency } from '../../core/field-format';
import { PermissionService } from '../../core/permissions';
import { ObjectTypeService } from '../../services/object-type.service';
import { currentLocale, I18nService } from '../../services/i18n';
import { TodayItem } from './today.models';
import { RowAction, rowAction, rowWhen } from './today-view';

// le righe di un blocco, usate dalla pagina e dall'elenco intero
@Component({
  selector: 'app-today-rows',
  imports: [RouterLink],
  templateUrl: './today-rows.html'
})
export class TodayRows {
  readonly items = input.required<TodayItem[]>();
  readonly blockKey = input.required<string>();
  readonly done = input.required<ReadonlySet<string>>();
  readonly complete = output<TodayItem>();
  readonly undo = output<TodayItem>();

  protected readonly i18n = inject(I18nService);
  private readonly types = inject(ObjectTypeService);
  private readonly permissions = inject(PermissionService);
  protected readonly money = formatCurrency;

  protected when(item: TodayItem): string {
    this.i18n.lang();
    return rowWhen(item.at, this.blockKey(), currentLocale(), this.i18n.t('today.allDay'));
  }

  // una chiamata si registra se il modulo è acceso e si possono scrivere le attività. Com'è andata una riunione lo chiede già il
  // server solo a chi può
  protected rowAction(item: TodayItem): RowAction | null {
    const calls = this.permissions.moduleOn('channel_phone') && this.permissions.can('activity', 'write');
    return this.blockKey() === 'recontact' && !calls ? null : rowAction(item, this.blockKey());
  }

  protected typeLabel(item: TodayItem): string {
    return this.types.objects()?.find((o) => o.key === item.objectKey)?.label ?? '';
  }
}
