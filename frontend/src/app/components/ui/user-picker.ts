import { Component, computed, inject, input, output } from '@angular/core';

import { UserDirectory } from '../../services/user-directory.service';

// Scelta di una persona dell'azienda. Senza elenco (chi guarda non lo può leggere) non mostra niente
@Component({
  selector: 'ui-user-picker',
  template: `
    @if (options(); as people) {
      <label class="flex items-center gap-1.5 text-xs text-base-content/60">
        {{ label() }}
        <select class="select select-xs rounded-sm" [disabled]="disabled()" (change)="pick($any($event.target).value)">
          <option value="" [disabled]="empty() === null" [selected]="!value()">{{ empty() ?? '—' }}</option>
          @for (p of people; track p.id) {
            <option [value]="p.id" [selected]="p.id === value()">{{ p.name }}</option>
          }
        </select>
      </label>
    }
  `
})
export class UiUserPicker {
  private readonly directory = inject(UserDirectory);

  readonly label = input.required<string>();
  // id della persona
  readonly value = input<string | null>(null);
  readonly disabled = input(false);
  // testo della scelta "nessuno"; null: una persona ci vuole
  readonly empty = input<string | null>(null);
  readonly valueChange = output<string | null>();

  // chi non lavora più qui resta visibile solo dove è già scelto
  protected readonly options = computed(() => this.directory.users()?.filter((p) => p.active || p.id === this.value()) ?? null);

  constructor() {
    this.directory.load();
  }

  protected pick(id: string): void {
    this.valueChange.emit(id || null);
  }
}
