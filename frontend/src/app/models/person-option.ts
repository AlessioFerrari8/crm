// GET /api/users/options: le persone tra cui scegliere, senza i dati che servono solo a chi gestisce gli utenti
export interface PersonOption {
  id: string;
  name: string;
  active: boolean;
}
