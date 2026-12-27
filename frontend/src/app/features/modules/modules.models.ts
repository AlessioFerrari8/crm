export type ModuleGroup = 'sales' | 'money' | 'work' | 'channels' | 'other';

// una riga di GET /api/modules. Nome e descrizione arrivano già nella lingua di chi guarda
export interface AppModule {
  key: string;
  name: string;
  description: string;
  group: ModuleGroup;
  types: string[];
  pages: string[];
  requires: string[];
  enabled: boolean;
  alwaysOn: boolean;
  onAtStart: boolean;
  records: number;
}

export interface ModuleChange {
  modules: AppModule[];
  // null quando non è cambiato niente
  undoToken: string | null;
  undoExpiresAt: string | null;
}

// i moduli accesi che senza questo non funzionano, anche per via di un altro, nell'ordine dell'elenco
export function dependents(key: string, modules: AppModule[]): AppModule[] {
  const off = new Set([key]);
  let size: number;
  do {
    size = off.size;
    for (const m of modules) if (m.enabled && m.requires.some((r) => off.has(r))) off.add(m.key);
  } while (off.size > size);
  return modules.filter((m) => m.key !== key && off.has(m.key));
}

// i moduli che hanno cambiato stato
export function changed(before: AppModule[], after: AppModule[]): AppModule[] {
  return after.filter((m) => before.find((b) => b.key === m.key)?.enabled !== m.enabled);
}
