package app.crm.services;

import app.crm.entities.ObjectType;
import app.crm.entities.Record;
import app.crm.security.Actor;

import java.util.Map;
import java.util.Set;

// una scrittura in corso, come la vedono i RecordHook. record ha ancora i valori di prima fino al salvataggio: quelli nuovi
// stanno in data, che si può modificare in beforeSave. changedKeys sono i campi che cambiano davvero, più ownerId, title e
// status quando non stanno in un campo
public record RecordChange(Actor actor, ObjectType type, Record record, Map<String, Object> beforeData, String beforeStatus,
                           Map<String, Object> data, Set<String> changedKeys, boolean created, WriteOrigin origin) {
}
