import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';

import { completionChange, Completions, UNDO_MS } from './completions';
import { TodayBlock, TodayItem } from './today.models';
import { belowMoney, greetingKey, mainBlocks, rowWhen } from './today-view';

const item: TodayItem = {
  id: 't1', objectKey: 'task', title: 'Richiamare', subtitle: null, at: '2041-03-10', amount: null,
  customer: null, overdue: false, canComplete: true, status: 'doing'
};

describe('completions', () => {
  beforeEach(() => vi.useFakeTimers());
  afterEach(() => vi.useRealTimers());

  it('closes at once and drops the row when the undo time is over', async () => {
    const save = vi.fn(() => Promise.resolve());
    const expired = vi.fn();
    const completions = new Completions(save, expired);
    completions.complete(item);
    expect(completions.done().has('t1')).toBe(true);
    expect(save).toHaveBeenCalledWith(item, true);
    await vi.advanceTimersByTimeAsync(UNDO_MS);
    expect(expired).toHaveBeenCalledWith(item, true);
  });

  it('undo reopens the row', async () => {
    const save = vi.fn(() => Promise.resolve());
    const expired = vi.fn();
    const completions = new Completions(save, expired);
    completions.complete(item);
    await completions.undo(item);
    expect(completions.done().has('t1')).toBe(false);
    expect(save).toHaveBeenLastCalledWith(item, false);
    await vi.advanceTimersByTimeAsync(UNDO_MS);
    expect(expired).not.toHaveBeenCalled();
  });

  it('a refused save leaves the row open', async () => {
    const completions = new Completions(() => Promise.reject(new Error('no')), vi.fn());
    completions.complete(item);
    await vi.advanceTimersByTimeAsync(0);
    expect(completions.done().has('t1')).toBe(false);
  });

  it('restores the previous status, and the reminder flag', () => {
    expect(completionChange(item, true)).toEqual({ status: 'done', data: { status: 'done' } });
    expect(completionChange(item, false)).toEqual({ status: 'doing', data: { status: 'doing' } });
    expect(completionChange({ ...item, status: null }, false)).toEqual({ data: { status: null } });
    expect(completionChange({ ...item, objectKey: 'reminder' }, false)).toEqual({ data: { done: false } });
  });
});

describe('today view', () => {
  const block = (key: string): TodayBlock => ({ key, total: 1, items: [item] });

  it('keeps the next days out of the main column, so the page can be empty with them', () => {
    expect(mainBlocks([block('upcoming')])).toEqual([]);
    expect(mainBlocks([block('waiting'), block('late')]).map((b) => b.key)).toEqual(['late', 'waiting']);
  });

  it('puts what I have to tell with my day, and who to contact again last', () => {
    expect(mainBlocks(['recontact', 'waiting', 'outcome', 'appointments', 'today'].map(block)).map((b) => b.key))
      .toEqual(['today', 'appointments', 'outcome', 'waiting', 'recontact']);
    expect(['late', 'outcome', 'waiting', 'recontact', 'something'].map(belowMoney)).toEqual([false, false, true, true, true]);
  });

  it('greets by hour and writes only the time for today', () => {
    expect([greetingKey(8), greetingKey(14), greetingKey(20)]).toEqual(['today.morning', 'today.afternoon', 'today.evening']);
    expect(rowWhen('2041-03-10', 'today', 'it-IT', 'x')).toBe('');
    expect(rowWhen('2041-03-10', 'appointments', 'it-IT', 'Tutto il giorno')).toBe('Tutto il giorno');
  });
});
