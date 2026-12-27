import { FileObject } from '../models/file-object';
import { API_BASE_URL } from './api-config';

// Il valore di un campo FILE o IMAGE caricato qui: l'indirizzo del file, col nome dopo il cancelletto
export function storedFile(file: Pick<FileObject, 'id' | 'filename'>): string {
  return new URL(`${API_BASE_URL}/api/files/${file.id}`, location.origin).href + '#' + encodeURIComponent(file.filename);
}

// null se il valore non è un file caricato qui (un nome scritto a mano, un indirizzo esterno)
export function readStoredFile(value: unknown): { href: string; name: string } | null {
  const m = /\/api\/files\/([0-9a-fA-F-]{36})(?:#(.*))?$/.exec(String(value ?? ''));
  if (!m) return null;
  let name = m[2] ?? '';
  try {
    name = decodeURIComponent(name);
  } catch {
    // resta com'è scritto
  }
  return { href: `${API_BASE_URL}/api/files/${m[1]}`, name: name || m[1].slice(0, 8) };
}
