import { signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { of } from 'rxjs';

import { NavService } from '../../core/nav';
import { PermissionService } from '../../core/permissions';
import { SettingsPagesService } from '../../core/settings-pages';
import { AuthService } from '../../services/auth.service';
import { ObjectTypeService } from '../../services/object-type.service';
import { RecordsService } from '../../services/records.service';
import { SetupService } from '../setup/setup.service';
import { ModulesPage } from './modules-page';
import { ModulesService } from './modules.service';

describe('the last invoice, asked when invoices are switched on', () => {
  const invoices = (enabled: boolean) => ({ key: 'invoices', name: 'Fatture', description: '', group: 'money', types: [], pages: [], requires: [], enabled, alwaysOn: false, records: 0 });
  const startInvoices = vi.fn((next: number) => of({ type: 'invoice', lastUsed: null, next, example: `FT2026-00${next}` }));

  function open(enabled: boolean) {
    TestBed.configureTestingModule({
      providers: [
        provideRouter([]),
        {
          provide: ModulesService,
          useValue: {
            list: () => of([invoices(enabled)]),
            set: () => of({ modules: [invoices(true)], undoToken: null }),
            invoiceNumbering: () => of({ type: 'invoice', lastUsed: null, next: 1, example: 'FT2026-0001' }),
            startInvoices
          }
        },
        { provide: PermissionService, useValue: { can: (resource: string) => resource === 'numbering' } },
        { provide: NavService, useValue: { sections: () => [] } },
        { provide: SettingsPagesService, useValue: { groups: () => [] } },
        { provide: ObjectTypeService, useValue: {} },
        { provide: RecordsService, useValue: {} },
        { provide: SetupService, useValue: { undoable: () => null } },
        { provide: AuthService, useValue: { user: signal(null) } }
      ]
    });
    const fixture = TestBed.createComponent(ModulesPage);
    fixture.detectChanges();
    return fixture;
  }

  const dialog = (el: HTMLElement) => el.querySelector('app-invoice-number');

  it('asks once, and starts after the number given', async () => {
    const fixture = open(false);
    const el: HTMLElement = fixture.nativeElement;
    expect(dialog(el)).toBeNull();
    el.querySelector<HTMLInputElement>('input[role=switch]')!.click();
    await fixture.whenStable();
    const input = dialog(el)!.querySelector('input')!;
    input.value = '41';
    input.dispatchEvent(new Event('input'));
    dialog(el)!.querySelector('form')!.dispatchEvent(new Event('submit'));
    await fixture.whenStable();
    expect(startInvoices).toHaveBeenCalledWith(42);
    expect(dialog(el)).toBeNull();
    expect(el.textContent).toContain('FT2026-0042');
  });

  it('does not ask who already had invoices on', async () => {
    const fixture = open(true);
    await fixture.whenStable();
    expect(dialog(fixture.nativeElement)).toBeNull();
    expect(fixture.nativeElement.textContent).toContain('FT2026-0001');
  });
});
