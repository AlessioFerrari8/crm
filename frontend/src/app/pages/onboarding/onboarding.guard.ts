import { inject } from '@angular/core';
import { CanActivateFn, Router } from '@angular/router';
import { catchError, map, of } from 'rxjs';

import { AuthService } from '../../services/auth.service';

// Serve a chi crea il primo account e al titolare che non ha ancora finito
export const onboardingGuard: CanActivateFn = () => {
  const auth = inject(AuthService);
  const router = inject(Router);
  const user = auth.user();
  if (user) {
    const open = user.installation?.fresh && !user.installation.setupDone && user.roles.includes('owner');
    return open || router.createUrlTree(['/']);
  }
  return auth.status().pipe(
    map((s) => !s.onboarded || router.createUrlTree(['/login'])),
    catchError(() => of(true))
  );
};
