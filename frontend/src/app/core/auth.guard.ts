import { inject } from '@angular/core';
import { CanActivateFn, Router } from '@angular/router';
import { catchError, map, of } from 'rxjs';

import { AuthService } from '../services/auth.service';

// Il signal user è già risolto a questo punto: provideAppInitializer in app.config.ts
// aspetta il primo GET /auth/me prima che il router attivi qualunque rotta
export const authGuard: CanActivateFn = () => {
  const authService = inject(AuthService);
  const router = inject(Router);
  if (authService.isAuthenticated()) return true;

  // un'installazione mai configurata comincia da lì, non da un login che nessuno può fare
  return authService.status().pipe(
    map((s) => router.createUrlTree([s.onboarded ? '/login' : '/onboarding'])),
    catchError(() => of(router.createUrlTree(['/login'])))
  );
};
