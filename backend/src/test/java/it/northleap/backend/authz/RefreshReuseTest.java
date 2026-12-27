package it.northleap.backend.authz;

import it.northleap.backend.entities.Session;
import it.northleap.backend.repositories.SessionRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletResponse;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

/** Un refresh token vale una volta sola; se ricompare, qualcuno l'ha copiato. */
class RefreshReuseTest extends AbstractSessionTest {

    @Autowired private SessionRepository sessions;
    @Autowired private JdbcTemplate jdbc;

    // due schede aperte che si svegliano insieme mandano lo stesso cookie: nessuna delle due deve uscire
    @Test
    void twoTabsCanRefreshTogether() throws Exception {
        Browser b = login(worker);
        CyclicBarrier start = new CyclicBarrier(2);
        Callable<MockHttpServletResponse> tab = () -> {
            start.await();
            return refresh(b);
        };
        List<Browser> tabs = new ArrayList<>();
        try (ExecutorService pool = Executors.newFixedThreadPool(2)) {
            for (Future<MockHttpServletResponse> f : List.of(pool.submit(tab), pool.submit(tab))) tabs.add(browser(f.get()));
        }
        for (Browser t : tabs) {
            assertEquals(200, read(t));
            assertEquals(200, refresh(t).getStatus());
        }
    }

    // un refresh token già usato che ricompare più tardi è stato copiato: si chiude quell'accesso, non gli altri dispositivi
    @Test
    void reusingAnOldRefreshTokenClosesThatLogin() throws Exception {
        Browser stolen = login(worker);
        Browser otherDevice = login(worker);
        Browser current = browser(refresh(stolen));
        ageRotation(stolen);

        assertEquals(401, refresh(stolen).getStatus());
        assertEquals(401, read(current));
        assertEquals(401, refresh(current).getStatus());
        assertEquals(200, read(browser(refresh(otherDevice))));
    }

    // le righe scritte prima dell'aggiornamento non hanno né famiglia né data di rotazione
    @Test
    void sessionsBornBeforeTheUpgradeStillRefresh() throws Exception {
        Browser b = login(worker);
        jdbc.update("update session set family_id = null, rotated_at = null where user_id = ?", worker.getId());

        Browser next = browser(refresh(b));
        assertEquals(200, read(next));
        ageRotation(b);
        assertEquals(401, refresh(b).getStatus());
        assertEquals(401, refresh(next).getStatus());
    }

    @Test
    void logoutClosesEveryTokenOfThatLogin() throws Exception {
        Browser first = login(worker);
        Browser a = browser(refresh(first));
        Browser b = browser(refresh(first));

        assertEquals(204, send(post("/api/auth/logout"), a.access(), a.refresh()).getStatus());
        for (Browser gone : List.of(first, a, b)) assertEquals(401, refresh(gone).getStatus());
    }

    private void ageRotation(Browser b) {
        Session row = sessions.findByRefreshHash(jwtService.hashToken(b.refresh().getValue())).orElseThrow();
        jdbc.update("update session set rotated_at = rotated_at - interval '1 minute', revoked_at = revoked_at - interval '1 minute' where id = ?", row.getId());
    }
}
