import { Component, inject, input, output } from '@angular/core';
import { RouterLink } from '@angular/router';

import { formatCurrency } from '../../core/field-format';
import { ObjectTypeService } from '../../services/object-type.service';
import { currentLocale, I18nService } from '../../services/i18n';
import { TodayItem } from './today.models';
import { rowWhen } from './today-view';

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
  protected readonly money = formatCurrency;

  protected when(item: TodayItem): string {
    this.i18n.lang();
    return rowWhen(item.at, this.blockKey(), currentLocale(), this.i18n.t('today.allDay'));
  }

  protected typeLabel(item: TodayItem): string {
    return this.types.objects()?.find((o) => o.key === item.objectKey)?.label ?? '';
  }
}
