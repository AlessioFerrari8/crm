import { Component } from '@angular/core';
import { TestBed } from '@angular/core/testing';

import { UiDialog } from '../components/ui/dialog';

import { Shortcuts } from './shortcuts';

@Component({ imports: [UiDialog], template: '<div uiDialog></div>' })
class Window {}

describe('shortcuts', () => {
  const press = (key: string, on: Element = document.body, init: KeyboardEventInit = {}) =>
    on.dispatchEvent(new KeyboardEvent('keydown', { key, bubbles: true, cancelable: true, ...init }));

  afterEach(() => (document.body.innerHTML = ''));

  it('runs on its key and not while typing', () => {
    let runs = 0;
    const off = TestBed.inject(Shortcuts).add({ keys: 'n', run: () => runs++ });
    press('n');
    document.body.innerHTML = '<input><textarea></textarea><select></select><div contenteditable="true"><b></b></div>';
    for (const el of document.body.querySelectorAll('input, textarea, select, b')) press('n', el);
    press('n', document.body, { ctrlKey: true });
    expect(runs).toBe(1);
    off();
    press('n');
    expect(runs).toBe(1);
  });

  it('runs a pair of keys, and [ typed with AltGr', () => {
    const runs: string[] = [];
    const shortcuts = TestBed.inject(Shortcuts);
    for (const keys of ['g c', 'c', '[']) shortcuts.add({ keys, run: () => runs.push(keys) });
    press('g');
    press('c');
    press('c');
    press('[', document.body, { ctrlKey: true, altKey: true, modifierAltGraph: true });
    expect(runs).toEqual(['g c', 'c', '[']);
  });

  it('runs an "always" key from a field too', () => {
    let runs = 0;
    TestBed.inject(Shortcuts).add({ keys: 'mod+k', always: true, run: () => runs++ });
    document.body.innerHTML = '<input>';
    press('K', document.body.querySelector('input')!, { metaKey: true });
    expect(runs).toBe(1);
  });

  it('stays quiet while a dialog is open', () => {
    let runs = 0;
    TestBed.inject(Shortcuts).add({ keys: 'n', run: () => runs++ });
    const window = TestBed.createComponent(Window);
    press('n');
    expect(runs).toBe(0);
    window.destroy();
    press('n');
    expect(runs).toBe(1);
  });
});
