export interface IPermission {
  read: boolean;
  write: boolean;
  execute: boolean;
  scope: 'OWN' | 'TEAM' | 'ALL';
}

// una voce del menu: chiave di un tipo o id di una pagina
export interface IMenuEntry {
  id: string;
}

export interface IMeResponse {
  userId: string;
  email: string;
  name: string;
  avatarUrl: string | null;
  roles: string[];
  mfaEnabled: boolean;
  // assenti con un server più vecchio
  permissions?: Record<string, IPermission>;
  disabledModules?: string[];
  // il menu scelto per l'azienda, senza quello che è spento. null: valgono i gruppi di sempre
  menu?: { first: IMenuEntry[]; other: IMenuEntry[] } | null;
  // fresh: nata vuota con questo programma; setupDone: la configurazione guidata è finita. null: non c'è ancora l'azienda
  installation?: { fresh: boolean; setupDone: boolean; trade: string | null } | null;
}
