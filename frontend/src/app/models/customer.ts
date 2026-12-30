// clienti e trattative: sulla loro scheda conta quello che ci si è detti, e la cronologia sta al centro
export const CUSTOMER_KEYS = ['company', 'contact', 'lead', 'opportunity'];

// GET /api/customers: aziende e privati insieme
export interface Customer {
  id: string;
  objectKey: string;
  title: string;
  phone?: string | null;
  email?: string | null;
  city?: string | null;
  vat?: string | null;
}

export type CustomerKind = 'all' | 'company' | 'private';

export interface CustomerPage {
  items: Customer[];
  nextCursor: string | null;
  total: number;
}

// GET /api/customers/similar
export interface SimilarCustomer {
  id: string;
  objectKey: string;
  title: string;
  city?: string | null;
  reason?: string;
}

// un record scelto o appena creato
export interface RecordRef {
  id: string;
  objectKey: string;
  title: string;
}
