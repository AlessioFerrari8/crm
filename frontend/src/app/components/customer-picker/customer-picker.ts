import { Component, computed, inject, input, model, signal } from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { FormControl, ReactiveFormsModule } from '@angular/forms';
import { debounceTime, distinctUntilChanged, map, of, switchMap, tap } from 'rxjs';

import { Customer, RecordRef } from '../../models/customer';
import { CustomerService } from '../../services/customer.service';
import { I18nService } from '../../services/i18n';
import { QuickCreateService } from '../../services/quick-create.service';

// Scelta di un cliente: aziende e privati nello stesso elenco. Se non c'è, si crea da qui
@Component({
  selector: 'app-customer-picker',
  imports: [ReactiveFormsModule],
  templateUrl: './customer-picker.html',
  host: { class: 'block relative' }
})
export class CustomerPicker {
  protected readonly i18n = inject(I18nService);
  private readonly customers = inject(CustomerService);
  private readonly quick = inject(QuickCreateService);

  readonly value = model<RecordRef | null>(null);
  readonly inputId = input('customer');

  protected readonly search = new FormControl('', { nonNullable: true });
  protected readonly term = signal('');
  protected readonly canCreate = computed(() => this.quick.canOpen('company') || this.quick.canOpen('private'));

  protected readonly results = toSignal(
    this.search.valueChanges.pipe(
      debounceTime(250),
      map((q) => q.trim()),
      distinctUntilChanged(),
      switchMap((q) => (q ? this.customers.search(q) : of<Customer[]>([])).pipe(tap(() => this.term.set(q))))
    ),
    { initialValue: [] as Customer[] }
  );

  protected pick(customer: RecordRef): void {
    this.value.set({ id: customer.id, objectKey: customer.objectKey, title: customer.title });
    this.clearSearch();
  }

  protected create(): void {
    const text = this.term();
    this.clearSearch();
    this.quick.open({ form: 'customer', text, done: (record) => this.value.set(record) });
  }

  // chiude solo l'elenco, non la finestra che contiene il campo
  protected onEscape(event: Event): void {
    if (!this.term()) return;
    event.preventDefault();
    this.clearSearch();
  }

  private clearSearch(): void {
    this.search.setValue('');
    this.term.set('');
  }
}
