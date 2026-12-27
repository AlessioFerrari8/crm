package it.northleap.backend.services;

import it.northleap.backend.AbstractIntegrationTest;
import it.northleap.backend.dtos.QueryRecordsDto;
import it.northleap.backend.entities.ObjectType;
import it.northleap.backend.entities.PermScope;
import it.northleap.backend.entities.Record;
import it.northleap.backend.repositories.ObjectTypeRepository;
import it.northleap.backend.repositories.RecordRepository;
import it.northleap.backend.repositories.TimeEntryRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.HashMap;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

// i tetti che stanno nell'SQL: con i mock non si proverebbero
@Transactional
class QueryLimitsTest extends AbstractIntegrationTest {

    @Autowired private ObjectTypeRepository objectTypeRepository;
    @Autowired private RecordRepository recordRepository;
    @Autowired private RecordQueryService recordQueryService;
    @Autowired private TimeEntryRepository timeEntryRepository;
    @Autowired private JdbcTemplate jdbc;

    private ObjectType type;

    @BeforeEach
    void seed() {
        type = new ObjectType();
        type.setKey("test_limits");
        type.setLabel("Limiti");
        type.setPluralLabel("Limiti");
        type = objectTypeRepository.save(type);
        for (String title : new String[]{"Officina Rossi Rovereto", "Officina Rossi Roveretto", "Zuccheri"}) {
            Record r = new Record();
            r.setObjectType(type);
            r.setTitle(title);
            r.setData(new HashMap<>());
            recordRepository.saveAndFlush(r);
        }
    }

    // LIMIT negativo per Postgres è un errore: la lista rispondeva 500
    @Test
    void una_pagina_di_dimensione_negativa_non_rompe_la_lista() {
        QueryRecordsDto q = new QueryRecordsDto();
        q.setPageSize(-5);

        var result = recordQueryService.query(type, q, PermScope.ALL, null);

        assertThat(result.items()).hasSize(1);
        assertThat(result.total()).isEqualTo(3);
    }

    @Test
    void i_duplicati_sono_i_titoli_che_si_somigliano() {
        assertThat(recordRepository.findDuplicates(type.getId(), 0.6, null)).singleElement()
                .satisfies(p -> assertThat(p.getScore()).isGreaterThan(0.6));
    }

    @Test
    void le_registrazioni_del_tempo_hanno_un_tetto() {
        UUID recordId = UUID.randomUUID();
        jdbc.update("""
                insert into time_entry (id, user_id, record_id, object_key, started_at, ended_at, created_at, minutes, billable, auto_closed)
                select gen_random_uuid(), ?, ?, 'ticket', now() - n * interval '1 minute', now(), now(), 1, true, false from generate_series(1, 1001) n
                """, UUID.randomUUID(), recordId);

        assertThat(timeEntryRepository.search(recordId, null, Instant.EPOCH, Instant.now())).hasSize(1000);
    }
}
