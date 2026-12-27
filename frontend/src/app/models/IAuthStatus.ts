export interface IAuthStatus {
  onboarded: boolean;
  registrationOpen: boolean;
  // il server vuole il codice messo da chi l'ha installato
  setupTokenRequired?: boolean;
}
