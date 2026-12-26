import { NgComponentOutlet } from '@angular/common';
import { Component, computed, input, OnInit, signal, Type } from '@angular/core';

import { RecordBlock, RecordBlockComponent } from '../../core/record-blocks';
import { RecordContext } from '../../core/record-context';

// carica il componente di un blocco e gli passa il record aperto
@Component({
  selector: 'app-record-block-outlet',
  imports: [NgComponentOutlet],
  template: `<ng-container *ngComponentOutlet="component(); inputs: inputs()" />`,
  host: { class: 'block' }
})
export class RecordBlockOutlet implements OnInit {
  readonly block = input.required<RecordBlock>();
  readonly ctx = input.required<RecordContext>();

  protected readonly component = signal<Type<RecordBlockComponent> | null>(null);
  protected readonly inputs = computed(() => ({ ctx: this.ctx() }));

  ngOnInit(): void {
    void this.block().load().then((component) => this.component.set(component));
  }
}
