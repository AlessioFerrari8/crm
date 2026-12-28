import { computed, inject, Signal } from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { catchError, of } from 'rxjs';

import { ROLE_KEYS } from '../../../core/roles';
import { Role } from '../../../models/admin';
import { AdminService } from '../../../services/admin.service';
import { I18nService } from '../../../services/i18n';
import { sortRoles } from './role-words';

// I ruoli che si possono dare, anche quelli creati a mano, con il loro nome. Chi può darli davvero lo decide il server
export function injectRoleChoices(): { choices: Signal<{ key: string; name: string }[]>; nameOf: (key: string) => string } {
  const i18n = inject(I18nService);
  const roles = toSignal(inject(AdminService).listRoles().pipe(catchError(() => of<Role[]>([]))), { initialValue: [] as Role[] });
  const choices = computed(() => {
    const all = sortRoles(roles());
    // chi non può leggere l'elenco vede i ruoli del programma
    return all.length
      ? all.map((r) => ({ key: r.key, name: r.system ? i18n.enumLabel('role', r.key) : r.label }))
      : ROLE_KEYS.map((key) => ({ key, name: i18n.enumLabel('role', key) }));
  });
  return { choices, nameOf: (key) => choices().find((c) => c.key === key)?.name ?? i18n.enumLabel('role', key) };
}
