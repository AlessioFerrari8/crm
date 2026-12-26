package it.northleap.backend.controllers;

import org.jsoup.Jsoup;
import org.jsoup.nodes.Element;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class CampaignTrackingControllerTest {

    private final CampaignTrackingController controller = new CampaignTrackingController(null, null);

    // con method=\"post\" (backslash letterali) il browser ricade su GET: si preme il pulsante e non ci si disiscrive mai
    @Test
    void la_conferma_di_disiscrizione_invia_un_post() {
        Element form = Jsoup.parse(controller.confirm("tok")).selectFirst("form");

        assertThat(form).isNotNull();
        assertThat(form.attr("method")).isEqualTo("post");
        assertThat(form.selectFirst("button").attr("type")).isEqualTo("submit");
    }
}
