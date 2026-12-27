package app.crm.authz;

import com.jayway.jsonpath.JsonPath;
import app.crm.dtos.UpsertRecordDto;
import app.crm.entities.Record;
import app.crm.entities.User;
import app.crm.services.RecordsService;
import app.crm.services.WriteOrigin;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

/** Audit 22: "sola lettura" valeva solo per chi usava la scheda, e lo stato si poteva scrivere a piacere. */
class ReadonlyFieldTest extends AbstractAuthzTest {

    @Autowired private RecordsService recordsService;
    private String type;
    private User owner;

    @BeforeEach
    void typeWithAReadonlyField() throws Exception {
        owner = user(systemRole("owner"));
        type = "t" + System.nanoTime();
        assertEquals(200, send(post("/api/objects"), """
                {"key":"%s","label":"Prova","pluralLabel":"Prove","fields":[
                  {"key":"name","label":"Nome","type":"TEXT"},
                  {"key":"code","label":"Codice","type":"TEXT","isReadonly":true},
                  {"key":"stage","label":"Fase","type":"STATUS","options":[{"value":"new","label":"Nuovo"},{"value":"won","label":"Vinto"}]}
                ]}""".formatted(type)).getStatus());
    }

    private MockHttpServletResponse send(MockHttpServletRequestBuilder request, String json) throws Exception {
        return mvc.perform(request.with(as(owner)).contentType(MediaType.APPLICATION_JSON).content(json)).andReturn().getResponse();
    }

    private Record existing(String code) {
        Record r = record(type, owner, "name", "Uno", "code", code, "stage", "new");
        r.setStatus("new");
        return records.save(r);
    }

    @Test
    void aReadonlyFieldKeepsItsValue() throws Exception {
        MockHttpServletResponse created = send(post("/api/records/{key}", type), "{\"data\":{\"name\":\"Uno\",\"code\":\"scelto da me\"}}");
        assertEquals(200, created.getStatus());
        Record born = records.findById(UUID.fromString(JsonPath.read(created.getContentAsString(), "$.id"))).orElseThrow();
        assertFalse(born.getData().containsKey("code"));

        Record r = existing("C-1");
        assertEquals(200, send(patch("/api/records/{key}/{id}", type, r.getId()), "{\"data\":{\"name\":\"Due\",\"code\":\"altro\"}}").getStatus());
        assertEquals("C-1", reload(r).getData().get("code"));
        assertEquals("Due", reload(r).getData().get("name"));
        assertEquals(200, send(patch("/api/records/{key}/{id}", type, r.getId()), "{\"data\":{\"code\":null}}").getStatus());
        assertEquals("C-1", reload(r).getData().get("code"));

        assertEquals(200, send(post("/api/records/{key}/bulk", type),
                "{\"action\":\"UPDATE\",\"ids\":[\"%s\"],\"set\":{\"code\":\"altro\",\"name\":\"Tre\"}}".formatted(r.getId())).getStatus());
        assertEquals("C-1", reload(r).getData().get("code"));
        assertEquals("Tre", reload(r).getData().get("name"));

        Record loser = existing("C-2");
        assertEquals(200, send(post("/api/records/{w}/merge/{l}", r.getId(), loser.getId()), "{\"fieldsFromLoser\":[\"code\"]}").getStatus());
        assertEquals("C-1", reload(r).getData().get("code"));
    }

    // un campo obbligatorio e di sola lettura si scrive una volta: senza un primo valore il record non nascerebbe
    @Test
    void aRequiredReadonlyFieldIsWrittenOnce() throws Exception {
        String key = "t" + System.nanoTime();
        assertEquals(200, send(post("/api/objects"), """
                {"key":"%s","label":"Prova","pluralLabel":"Prove","fields":[
                  {"key":"serial","label":"Matricola","type":"TEXT","isReadonly":true,"required":true}]}""".formatted(key)).getStatus());
        MockHttpServletResponse created = send(post("/api/records/{key}", key), "{\"data\":{\"serial\":\"S-1\"}}");
        assertEquals(200, created.getStatus());
        UUID id = UUID.fromString(JsonPath.read(created.getContentAsString(), "$.id"));
        assertEquals(200, send(patch("/api/records/{key}/{id}", key, id), "{\"data\":{\"serial\":\"S-2\"}}").getStatus());
        assertEquals("S-1", records.findById(id).orElseThrow().getData().get("serial"));
    }

    // la posta in arrivo e il calendario collegato scrivono proprio i campi che a mano non si toccano
    @Test
    void theCrmItselfCanStillWriteIt() {
        UpsertRecordDto dto = new UpsertRecordDto();
        dto.setData(new HashMap<>(Map.of("name", "Importato", "code", "EXT-1")));
        Record r = recordsService.createInternal(actor(owner), type, dto, null, WriteOrigin.SYSTEM);
        assertEquals("EXT-1", reload(r).getData().get("code"));

        dto.setData(new HashMap<>(Map.of("code", "EXT-2")));
        recordsService.updateInternal(actor(owner), type, r.getId(), dto, null, app.crm.services.WriteOrigin.SYSTEM);
        assertEquals("EXT-2", reload(r).getData().get("code"));
    }

    @Test
    void theStatusMustBeOneOfTheDeclaredOnes() throws Exception {
        Record r = existing("C-1");
        assertEquals(400, send(patch("/api/records/{key}/{id}", type, r.getId()), "{\"data\":{},\"status\":\"inventato\"}").getStatus());
        assertEquals(400, send(post("/api/records/{key}", type), "{\"data\":{\"name\":\"Uno\"},\"status\":\"inventato\"}").getStatus());
        assertEquals("new", reload(r).getStatus());

        assertEquals(200, send(patch("/api/records/{key}/{id}", type, r.getId()), "{\"data\":{},\"status\":\"won\"}").getStatus());
        assertEquals("won", reload(r).getStatus());
        assertEquals("won", reload(r).getData().get("stage"));
        assertEquals(List.of("won"), records.findAllById(List.of(r.getId())).stream().map(Record::getStatus).toList());
    }

    // la scorciatoia "status" del body non deve scavalcare la sola lettura scrivendo la colonna
    @Test
    void aReadonlyStatusStaysAsItIs() throws Exception {
        String key = "s" + System.nanoTime();
        assertEquals(200, send(post("/api/objects"), """
                {"key":"%s","label":"Prova","pluralLabel":"Prove","fields":[
                  {"key":"name","label":"Nome","type":"TEXT"},
                  {"key":"stage","label":"Fase","type":"STATUS","isReadonly":true,"options":[{"value":"new","label":"Nuovo"},{"value":"won","label":"Vinto"}]}
                ]}""".formatted(key)).getStatus());
        Record r = record(key, owner, "name", "Uno", "stage", "new");
        r.setStatus("new");
        records.save(r);

        assertEquals(200, send(patch("/api/records/{key}/{id}", key, r.getId()), "{\"data\":{},\"status\":\"won\"}").getStatus());

        assertEquals("new", reload(r).getStatus());
        assertEquals("new", reload(r).getData().get("stage"));
    }
}
