// L'unico punto che costruisce il link a un elenco filtrato: quando c'è listLink (core/list-link) si cambia qui
export function todayListLink(key: string): string[] {
  return ['/today', key];
}
