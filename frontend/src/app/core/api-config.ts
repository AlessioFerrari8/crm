// L'API sta sulla stessa origine dell'app: in produzione la inoltra nginx (nginx.conf), con `ng serve` proxy.conf.json.
// Assoluto e non vuoto: così anche un indirizzo da copiare o da incorporare altrove è completo
export const API_BASE_URL = window.location.origin;
