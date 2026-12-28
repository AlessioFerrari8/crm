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

  // eliminare, ripristinare e svuotare dal cestino: con "Solo i propri" solo il proprietario, anche se il record è
  // assegnato a chi lo guarda (RecordAccessService.removalFilter)
  canRemove(resource: string, ownerId: string | null | undefined): boolean {
    if (!this.can(resource, 'write')) return false;
    const user = this.user();
    const permission = user?.permissions?.[resource];
    if (!permission || permission.scope !== 'OWN') return true;
    return ownerId != null && ownerId === user?.userId;
  }

  // modulo spento nelle impostazioni dell'installazione
  moduleOn(key: string): boolean {
    return !this.user()?.disabledModules?.includes(key);
  }
}
