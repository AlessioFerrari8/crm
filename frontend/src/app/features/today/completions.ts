import { signal } from '@angular/core';

import { UpsertRecordDto } from '../../models/record';
import { TodayItem } from './today.models';

export const UNDO_MS = 6000;

// la modifica che chiude la riga o la riporta com'era
export function completionChange(item: TodayItem, closed: boolean): UpsertRecordDto {
  if (item.objectKey === 'reminder') return { data: { done: closed } };
  const status = closed ? 'done' : item.status;
  return status ? { status, data: { status } } : { data: { status: null } };
}

// Spunta ottimistica: la riga è chiusa subito, per qualche secondo si può annullare, poi se ne va
export class Completions {
  readonly done = signal<ReadonlySet<string>>(new Set());
  private readonly pending = new Map<string, { timer: ReturnType<typeof setTimeout>; sent: Promise<boolean> }>();

  constructor(
    private readonly save: (item: TodayItem, closed: boolean) => Promise<unknown>,
    // chiamata allo scadere di "Annulla"; idle = non ci sono altre spunte in attesa
    private readonly expired: (item: TodayItem, idle: boolean) => void
  ) {}

  complete(item: TodayItem): void {
    if (this.pending.has(item.id)) return;
    this.mark(item.id, true);
    const sent = this.save(item, true).then(
      () => true,
      () => {
        this.forget(item.id);
        return false;
      }
    );
    const timer = setTimeout(() => {
      this.pending.delete(item.id);
      void sent.then((ok) => {
        if (!ok) return;
        this.expired(item, this.pending.size === 0);
        this.mark(item.id, false);
      });
    }, UNDO_MS);
    this.pending.set(item.id, { timer, sent });
  }

  async undo(item: TodayItem): Promise<void> {
    const entry = this.pending.get(item.id);
    if (!entry) return;
    this.forget(item.id);
    // la riapertura parte solo dopo che la chiusura è arrivata
    if (await entry.sent) {
      await this.save(item, false).catch(() => this.mark(item.id, true));
    }
  }

  dispose(): void {
    this.pending.forEach((p) => clearTimeout(p.timer));
    this.pending.clear();
  }

  private forget(id: string): void {
    clearTimeout(this.pending.get(id)?.timer);
    this.pending.delete(id);
    this.mark(id, false);
  }

  private mark(id: string, done: boolean): void {
    this.done.update((current) => {
      const next = new Set(current);
      if (done) next.add(id);
      else next.delete(id);
      return next;
    });
  }
}
