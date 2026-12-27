package app.crm.modules;

// un modulo dichiarato prima delle sue pagine (BuiltinModule.awaited) compare solo quando chi le scrive registra
// questo bean con la sua chiave
public record ModuleReady(String key) {
}
