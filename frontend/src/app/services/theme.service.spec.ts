import { TestBed } from '@angular/core/testing';

import { ThemeService } from './theme.service';

describe('theme', () => {
  beforeEach(() => localStorage.clear());
  const start = (stored: Record<string, string>, systemDark = false) => {
    Object.entries(stored).forEach(([k, v]) => localStorage.setItem(k, v));
    window.matchMedia = (() => ({ matches: systemDark, addEventListener: () => undefined })) as unknown as typeof window.matchMedia;
    return TestBed.inject(ThemeService).theme();
  };

  it('is light unless something else was chosen', () => expect(start({}, true)).toBe('light'));
  it('ignores the dark theme once taken from the device', () => expect(start({ theme: 'dark' }, true)).toBe('light'));
  it('keeps the dark theme chosen on a light device', () => expect(start({ theme: 'dark' })).toBe('dark'));
  it('follows the device when asked', () => expect(start({ 'theme-choice': 'system' }, true)).toBe('dark'));
});
