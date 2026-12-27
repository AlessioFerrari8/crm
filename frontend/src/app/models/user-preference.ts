export type SymbolPlacement = 'BEFORE' | 'AFTER';

export interface UserPreference {
    currency: string;
    groupSeparator: string;
    decimalSeparator: string;
    symbolPlacement: SymbolPlacement;
    currencyDecimals: number;
    truncateTrailingZeros: boolean;
    dateFormat: string;
    // assenti con un server che non li conserva
    locale?: string | null;
    theme?: string | null;
}

// gli stessi default del backend (UserPreference.java). Servono perché
// la formattazione deve funzionare anche prima che la GET sia tornata
// senza al primo render le liste mostrerebbero nuermi grezzi
export const DEFAULT_PREFERENCE: UserPreference = {
    currency: 'EUR',
    groupSeparator: '.',
    decimalSeparator: ',',
    symbolPlacement: 'AFTER',
    currencyDecimals: 2,
    truncateTrailingZeros: false,
    dateFormat: 'dd/MM/yyyy',
};
