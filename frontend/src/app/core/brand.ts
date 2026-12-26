// nome del prodotto: si cambia solo qui (index.html e manifest li confronta scripts/check-i18n.mjs)
export const APP_NAME = 'Bandolo';

export function pageTitle(page?: string | null): string {
  return page ? `${page} · ${APP_NAME}` : APP_NAME;
}
