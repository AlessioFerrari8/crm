import { Component, signal } from '@angular/core';
import { ComponentFixture, TestBed } from '@angular/core/testing';

import { dialogOpen } from './dialog';
import { UiModal } from './modal';

@Component({
  imports: [UiModal],
  template: `
    <button id="opener" (click)="outer.set(true)">apri</button>
    @if (outer()) {
      <ui-modal title="Prima" (close)="outer.set(false)">
        <input id="name" autofocus (keydown)="onKey($event)" />
        <button id="again" (click)="inner.set(true)">ancora</button>
      </ui-modal>
    }
    @if (inner()) {
      <ui-modal title="Seconda" (close)="inner.set(false)"><button id="last">fine</button></ui-modal>
    }
  `
})
class Host {
  readonly outer = signal(false);
  readonly inner = signal(false);
  readonly swallow = signal(false);

  onKey(e: Event): void {
    if (this.swallow()) e.preventDefault();
  }
}

describe('dialogs', () => {
  let fixture: ComponentFixture<Host>;
  const el = (id: string) => document.getElementById(id)!;
  const click = async (id: string) => {
    el(id).focus();
    el(id).click();
    await fixture.whenStable();
  };
  const press = async (key: string, shiftKey = false) => {
    const event = new KeyboardEvent('keydown', { key, shiftKey, bubbles: true, cancelable: true });
    (document.activeElement ?? document.body).dispatchEvent(event);
    await fixture.whenStable();
    return event;
  };

  beforeEach(async () => {
    fixture = TestBed.createComponent(Host);
    document.body.append(fixture.nativeElement);
    fixture.autoDetectChanges();
    await fixture.whenStable();
  });
  afterEach(() => fixture.nativeElement.remove());

  it('takes the focus and gives it back with Esc', async () => {
    await click('opener');
    expect(dialogOpen()).toBe(true);
    expect(document.querySelector('[role=dialog]')!.getAttribute('aria-label')).toBe('Prima');
    expect(document.activeElement).toBe(el('name'));
    await press('Escape');
    expect(fixture.componentInstance.outer()).toBe(false);
    expect(document.activeElement).toBe(el('opener'));
    expect(dialogOpen()).toBe(false);
  });

  it('keeps Tab inside', async () => {
    await click('opener');
    el('again').focus();
    await press('Tab');
    // il primo è la ✕ della testata
    expect(document.activeElement?.getAttribute('aria-label')).toBeTruthy();
    await press('Tab', true);
    expect(document.activeElement).toBe(el('again'));
    el('opener').focus();
    await press('Tab');
    expect(document.querySelector('[role=dialog]')!.contains(document.activeElement)).toBe(true);
  });

  it('answers only in the window on top', async () => {
    await click('opener');
    await click('again');
    await press('Escape');
    expect([fixture.componentInstance.outer(), fixture.componentInstance.inner()]).toEqual([true, false]);
    expect(document.activeElement).toBe(el('again'));
    await press('Escape');
    expect(fixture.componentInstance.outer()).toBe(false);
  });

  it('leaves alone an Esc already used inside', async () => {
    fixture.componentInstance.swallow.set(true);
    await click('opener');
    await press('Escape');
    expect(fixture.componentInstance.outer()).toBe(true);
  });
});
