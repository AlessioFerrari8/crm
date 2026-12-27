export interface IPermission {
  read: boolean;
  write: boolean;
  execute: boolean;
  scope: 'OWN' | 'TEAM' | 'ALL';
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
}
