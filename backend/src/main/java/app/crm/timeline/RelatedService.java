package app.crm.timeline;

import app.crm.dtos.ObjectTypeView;
import app.crm.entities.FieldType;
import app.crm.entities.ObjectType;
import app.crm.entities.PermScope;
import app.crm.entities.Record;
import app.crm.repositories.ObjectTypeRepository;
import app.crm.repositories.RecordRepository;
import app.crm.security.Actor;
import app.crm.security.PermAction;
import app.crm.services.ObjectTypeViews;
import app.crm.services.RbacService;
import app.crm.services.RecordAccessService;
import app.crm.services.ScopeFilter;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

// I riquadri a lato della scheda: "Preventivi (5)", "Fatture (12)". Un riquadro per ogni campo che punta al tipo del record
// aperto; il conteggio e le righe escono dalla stessa query, con i permessi dentro
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class RelatedService {

    private static final int ROWS = 5;
    private static final int COLUMNS = 4;
    // in cinque righe non ci stanno, o sono id che andrebbero prima tradotti
    private static final Set<FieldType> NO_COLUMN = EnumSet.of(FieldType.RELATION, FieldType.USER, FieldType.LONGTEXT,
            FieldType.RICHTEXT, FieldType.JSON, FieldType.FILE);

    private final NamedParameterJdbcTemplate jdbc;
    private final RecordAccessService recordAccess;
    private final RbacService rbac;
    private final ObjectTypeRepository objectTypes;
    private final ObjectTypeViews views;
    private final RecordRepository records;

    private record Citing(UUID typeId, String field, boolean anyTarget) {
    }

    private record Found(List<UUID> ids, long count) {
    }

    public List<RelatedPanel> panels(Actor actor, UUID recordId) {
        Record opened = recordAccess.assertReadable(actor, recordId);
        List<Citing> citing = jdbc.query("SELECT t.id, f.key, " + RecordRelations.TARGET + " = '' AS any_target FROM field_def f JOIN object_type t ON t.id = f.object_type_id "
                        + "WHERE f.type = 'RELATION' AND f.is_hidden = false AND " + RecordRelations.TARGET + " IN ('', :target) "
                        + "ORDER BY t.sort_order, t.key, f.sort_order, f.key", Map.of("target", opened.getObjectType().getKey()),
                (rs, n) -> new Citing(rs.getObject("id", UUID.class), rs.getString("key"), rs.getBoolean("any_target")));
        Map<UUID, ObjectType> types = objectTypes.findAllById(citing.stream().map(Citing::typeId).toList()).stream()
                .collect(Collectors.toMap(ObjectType::getId, Function.identity()));

        List<RelatedPanel> panels = new ArrayList<>();
        for (Citing c : citing) {
            ObjectType type = types.get(c.typeId());
            Optional<PermScope> scope = recordAccess.readScope(actor, type.getKey());
            if (scope.isEmpty()) continue;
            Found found = find(recordAccess.scopeFilter(actor, scope.get(), type.getKey()), c, recordId);
            // un campo che può citare qualunque tipo si mostra solo se cita davvero questo record
            if (c.anyTarget() && found.count() == 0) continue;
            panels.add(panel(actor, views.of(type, true), c.field(), found));
        }
        return panels;
    }

    private Found find(ScopeFilter filter, Citing citing, UUID recordId) {
        Map<String, Object> params = new HashMap<>(Map.of("type", citing.typeId(), "field", citing.field(), "id", recordId, "limit", ROWS));
        params.put("me", filter.ownerId());
        long[] count = new long[1];
        List<UUID> ids = jdbc.query("SELECT r.id, count(*) OVER () AS total FROM record r WHERE r.object_type_id = :type AND r.is_deleted = false AND "
                + RecordRelations.cites("r", "CAST(:field AS text)", "CAST(:id AS uuid)") + " AND " + filter.toSql("r", "me")
                + " ORDER BY r.created_at DESC, r.id DESC LIMIT :limit", params, (rs, n) -> {
            count[0] = rs.getLong("total");
            return rs.getObject("id", UUID.class);
        });
        return new Found(ids, count[0]);
    }

    private RelatedPanel panel(Actor actor, ObjectTypeView type, String field, Found found) {
        List<RelatedPanel.Column> columns = type.fields().stream()
                .filter(f -> f.showInList() && !f.hidden() && !NO_COLUMN.contains(f.type()) && !Record.PRIVATE_KEYS.contains(f.key())).limit(COLUMNS)
                .map(f -> new RelatedPanel.Column(f.key(), f.label(), f.type())).toList();
        Map<UUID, Record> byId = found.ids().isEmpty() ? Map.of() : records.findAllById(found.ids()).stream()
                .collect(Collectors.toMap(Record::getId, Function.identity()));
        List<RelatedPanel.Row> rows = found.ids().stream().map(byId::get).map(r -> {
            Map<String, Object> values = new HashMap<>();
            columns.forEach(c -> values.put(c.key(), r.getData().get(c.key())));
            return new RelatedPanel.Row(r.getId(), r.getTitle(), r.getStatus(), values);
        }).toList();
        String fieldLabel = type.fields().stream().filter(f -> f.key().equals(field)).map(ObjectTypeView.Field::label).findFirst().orElse(field);
        return new RelatedPanel(type.key(), type.pluralLabel(), field, fieldLabel, found.count(),
                rbac.resolve(actor.roleIds(), type.key(), PermAction.WRITE).allowed(), columns, rows);
    }
}
