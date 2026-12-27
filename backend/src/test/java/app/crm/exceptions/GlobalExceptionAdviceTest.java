package app.crm.exceptions;

import app.crm.controllers.ReportController;
import app.crm.services.ReportEngine;
import app.crm.services.ReportService;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.io.IOException;
import java.util.Collections;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.startsWith;
import static org.mockito.Mockito.mock;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class GlobalExceptionAdviceTest {

    private final MockMvc mvc = MockMvcBuilders.standaloneSetup(new ReportController(mock(ReportService.class), mock(ReportEngine.class)))
            .setControllerAdvice(new GlobalExceptionAdvice()).build();

    @Test
    void un_report_troppo_grande_e_un_errore_di_chi_lo_chiede() throws Exception {
        String rows = String.join(",", Collections.nCopies(11, "{\"field\":\"status\"}"));

        mvc.perform(post("/api/reports/run").contentType(MediaType.APPLICATION_JSON).content("{\"rows\":[" + rows + "]}"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.message").value(startsWith("Il report è troppo grande")));
    }

    @Test
    void un_json_rotto_non_e_un_errore_del_server() throws Exception {
        mvc.perform(post("/api/reports/run").contentType(MediaType.APPLICATION_JSON).content("{"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void un_verbo_sbagliato_non_e_un_errore_del_server() throws Exception {
        mvc.perform(put("/api/reports/run")).andExpect(status().isMethodNotAllowed());
    }

    @Test
    void una_scheda_chiusa_a_meta_non_e_un_errore() {
        GlobalExceptionAdvice advice = new GlobalExceptionAdvice();
        assertThat(advice.handleUnexpected(new IllegalStateException(new IOException("Broken pipe")))).isNull();
        assertThat(advice.handleUnexpected(new IllegalStateException("altro")).getStatusCode().value()).isEqualTo(500);
    }
}
