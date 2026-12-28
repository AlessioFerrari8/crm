package app.crm.modules;

// di un tipo solo quello che serve per sapere se è acceso, senza caricarne i campi
public record TypeSwitch(String key, String moduleKey, boolean enabled) {
}
