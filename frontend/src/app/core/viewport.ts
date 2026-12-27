import { DestroyRef, inject, Signal, signal } from '@angular/core';

// vero sotto il punto in cui la barra laterale diventa un pannello che si apre dal menu (lg di Tailwind).
// Da chiamare dove si può usare inject()
export function smallScreen(): Signal<boolean> {
  const query = window.matchMedia?.('(max-width: 1023px)');
  const small = signal(query?.matches ?? false);
  const onChange = (e: MediaQueryListEvent) => small.set(e.matches);
  query?.addEventListener('change', onChange);
  inject(DestroyRef).onDestroy(() => query?.removeEventListener('change', onChange));
  return small.asReadonly();
}
