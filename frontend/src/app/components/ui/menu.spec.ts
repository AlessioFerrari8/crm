import { Component, signal } from '@angular/core';
import { ComponentFixture, TestBed } from '@angular/core/testing';

import { MenuItem, UiMenu } from './menu';

@Component({
  imports: [UiMenu],
  template: `
    <div id="clip">
      <ui-menu label="Azioni" [items]="items" [up]="up()" [center]="center()" [narrow]="narrow()" />
    </div>
  `
})
class Host {
  readonly items: MenuItem[] = [{ label: 'Uno', run: () => undefined }];
  readonly up = signal(false);
  readonly center = signal(false);
  readonly narrow = signal(false);
}

const rect = (left: number, top: number, width: number, height = 24): DOMRect =>
  ({ left, right: left + width, top, bottom: top + height, width, height, x: left, y: top, toJSON: () => ({}) }) as DOMRect;

const place = (el: Element, r: DOMRect) => Object.defineProperty(el, 'getBoundingClientRect', { configurable: true, value: () => r });

const setWidth = (width: number) => Object.defineProperty(window, 'innerWidth', { configurable: true, value: width });

describe('ui-menu', () => {
  let fixture: ComponentFixture<Host>;
  let menu: HTMLElement;
  let clip: HTMLElement;
  let side: HTMLElement;
  const originalWidth = window.innerWidth;

  const click = async () => {
    menu.querySelector('button')!.click();
    await new Promise((r) => setTimeout(r));
    await fixture.whenStable();
  };
  const list = () => menu.querySelector('ul');

  beforeEach(async () => {
    fixture = TestBed.createComponent(Host);
    document.body.append(fixture.nativeElement);
    fixture.autoDetectChanges();
    await fixture.whenStable();
    menu = fixture.nativeElement.querySelector('ui-menu');
    clip = fixture.nativeElement.querySelector('#clip');
  });

  afterEach(() => {
    setWidth(originalWidth);
    side?.remove();
    fixture.nativeElement.remove();
  });

  const addSidebar = (visible: boolean, right: number) => {
    side = document.createElement('div');
    side.className = 'drawer-side';
    side.style.visibility = visible ? 'visible' : 'hidden';
    const panel = document.createElement('aside');
    side.append(panel);
    document.body.append(side);
    place(panel, rect(0, 0, right, 800));
  };

  it('opens to the left of the button when the right side would sit under the sidebar', async () => {
    setWidth(1280);
    addSidebar(true, 232);
    place(menu, rect(256, 80, 94));
    await click();
    expect(list()!.classList.contains('right-0')).toBe(false);
  });

  it('ignores a hidden sidebar on a phone', async () => {
    setWidth(390);
    addSidebar(false, 232);
    place(menu, rect(200, 80, 90));
    await click();
    expect(list()!.classList.contains('right-0')).toBe(true);
  });

  it('stays inside an ancestor that clips horizontally', async () => {
    setWidth(1280);
    clip.style.overflow = 'hidden';
    place(clip, rect(300, 0, 500, 800));
    place(menu, rect(320, 80, 100));
    await click();
    expect(list()!.classList.contains('right-0')).toBe(false);
  });

  it('uses the narrower width for sidebar menus', async () => {
    setWidth(1280);
    clip.style.overflow = 'hidden';
    place(clip, rect(100, 0, 500, 800));
    place(menu, rect(250, 80, 50));
    fixture.componentInstance.narrow.set(true);
    await fixture.whenStable();
    await click();
    expect(list()!.className).toContain('w-48');
    expect(list()!.classList.contains('right-0')).toBe(true);

    await click();
    fixture.componentInstance.narrow.set(false);
    await fixture.whenStable();
    await click();
    expect(list()!.className).toContain('w-56');
    expect(list()!.classList.contains('right-0')).toBe(false);
  });

  it('keeps opening upwards and centred where asked', async () => {
    setWidth(390);
    place(menu, rect(40, 700, 80));
    fixture.componentInstance.up.set(true);
    await fixture.whenStable();
    await click();
    expect(list()!.classList.contains('bottom-full')).toBe(true);
    expect(list()!.classList.contains('right-0')).toBe(false);
    await click();

    place(menu, rect(300, 700, 60));
    fixture.componentInstance.up.set(false);
    fixture.componentInstance.center.set(true);
    await fixture.whenStable();
    await click();
    expect(list()!.classList.contains('left-1/2')).toBe(true);
    expect(list()!.classList.contains('-translate-x-1/2')).toBe(true);
    expect(list()!.classList.contains('right-0')).toBe(false);
  });
});
