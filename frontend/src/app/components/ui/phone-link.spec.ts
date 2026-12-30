import { signal } from '@angular/core';
import { ComponentFixture, TestBed } from '@angular/core/testing';

import { AuthService } from '../../services/auth.service';
import { I18nService } from '../../services/i18n';
import { UiPhoneLink } from './phone-link';

describe('ui-phone-link', () => {
  const user = signal<{ disabledModules?: string[]; permissions?: Record<string, unknown> } | null>({});
  let fixture: ComponentFixture<UiPhoneLink>;

  const labels = async (): Promise<string[]> => {
    (fixture.nativeElement.querySelector('ui-menu > button') as HTMLButtonElement).click();
    await new Promise((r) => setTimeout(r));
    await fixture.whenStable();
    return [...fixture.nativeElement.querySelectorAll('ul[role=menu] button')].map((b) => (b.textContent ?? '').trim());
  };

  const render = async (number = '333 1234567') => {
    fixture = TestBed.createComponent(UiPhoneLink);
    fixture.componentRef.setInput('number', number);
    fixture.autoDetectChanges();
    await fixture.whenStable();
  };

  beforeEach(() => {
    user.set({});
    TestBed.configureTestingModule({ providers: [{ provide: AuthService, useValue: { user } }] });
    TestBed.inject(I18nService).use('it');
  });

  it('makes the number a tel link and offers Call, WhatsApp and Copy', async () => {
    await render();
    const a = fixture.nativeElement.querySelector('a') as HTMLAnchorElement;
    expect(a.getAttribute('href')).toBe('tel:+393331234567');
    expect(await labels()).toEqual(['Chiama', 'WhatsApp', 'Copia']);
  });

  it('opens WhatsApp in a new tab with noopener', async () => {
    await render();
    const seen: { href: string; target: string; rel: string }[] = [];
    const original = HTMLAnchorElement.prototype.click;
    HTMLAnchorElement.prototype.click = function (this: HTMLAnchorElement) {
      seen.push({ href: this.getAttribute('href') ?? '', target: this.target, rel: this.rel });
    };
    try {
      await labels();
      const wa = [...fixture.nativeElement.querySelectorAll('ul[role=menu] button')].find((b) => (b.textContent ?? '').includes('WhatsApp')) as HTMLButtonElement;
      wa.click();
      await fixture.whenStable();
      expect(seen).toEqual([{ href: 'https://wa.me/393331234567', target: '_blank', rel: 'noopener' }]);
    } finally {
      HTMLAnchorElement.prototype.click = original;
    }
  });

  it('drops WhatsApp when channel_whatsapp is off', async () => {
    user.set({ disabledModules: ['channel_whatsapp'] });
    await render();
    expect(fixture.nativeElement.querySelector('a').getAttribute('href')).toBe('tel:+393331234567');
    expect(await labels()).toEqual(['Chiama', 'Copia']);
  });

  it('drops the tel link and Call when channel_phone is off', async () => {
    user.set({ disabledModules: ['channel_phone'] });
    await render();
    expect(fixture.nativeElement.querySelector('a')).toBeNull();
    expect((fixture.nativeElement as HTMLElement).textContent).toContain('333 1234567');
    expect(await labels()).toEqual(['WhatsApp', 'Copia']);
  });
});
