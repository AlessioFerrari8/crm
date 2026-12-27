import { inject, Service } from '@angular/core';

import { AuthService } from '../services/auth.service';

export type PermissionAction = 'read' | 'write' | 'execute';

// Che cosa mostrare a chi ha fatto l'accesso, da GET /api/auth/me. Decide comunque il server: qui si evita solo di
// offrire quello che rifiuterebbe. `resource` è la chiave di un tipo o una delle risorse fisse (page, chart, user, ...)
@Service()
export class PermissionService {
  private readonly user = inject(AuthService).user;

  can(resource: string, action: PermissionAction): boolean {
    const permissions = this.user()?.permissions;
    // un server più vecchio non li manda: si mostra tutto, come prima
    if (!permissions) return true;
    return permissions[resource]?.[action] ?? false;
  }

  // modulo spento nelle impostazioni dell'installazione
  moduleOn(key: string): boolean {
    return !this.user()?.disabledModules?.includes(key);
  }
}
