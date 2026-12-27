package it.northleap.backend.authz;

import it.northleap.backend.entities.Workspace;
import it.northleap.backend.repositories.WorkspaceRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

/** Audit 16: il primo che configura l'istanza ne diventa owner, quindi di "primi" ce ne può essere uno solo. */
class OnboardingTest extends AbstractAuthzTest {

    @Autowired private WorkspaceRepository workspaces;
    private List<Workspace> before;

    // il database è condiviso con le altre classi: si riparte da un'istanza vergine e poi si rimette tutto com'era
    @BeforeEach
    void emptyInstance() {
        before = workspaces.findAll();
        workspaces.deleteAll();
    }

    @AfterEach
    void putBack() {
        Set<UUID> created = workspaces.findAll().stream().map(Workspace::getId).collect(Collectors.toSet());
        workspaces.deleteAllById(created);
        for (Workspace w : before) {
            w.setId(null);
            workspaces.save(w);
        }
    }

    private int onboard(String email) throws Exception {
        return mvc.perform(post("/api/auth/onboarding").with(anonymous()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"workspaceName\":\"Prova\",\"name\":\"Ada\",\"email\":\"%s\",\"password\":\"%s\"}".formatted(email, PASSWORD)))
                .andReturn().getResponse().getStatus();
    }

    @Test
    void twoOnboardingsAtOnceCreateOneOwner() throws Exception {
        CyclicBarrier start = new CyclicBarrier(2);
        List<Future<Integer>> answers = new ArrayList<>();
        try (ExecutorService pool = Executors.newFixedThreadPool(2)) {
            for (int i = 0; i < 2; i++) {
                Callable<Integer> one = () -> {
                    start.await();
                    return onboard("o" + UUID.randomUUID().toString().replace("-", "") + "@test.com");
                };
                answers.add(pool.submit(one));
            }
        }
        List<Integer> statuses = new ArrayList<>();
        for (Future<Integer> a : answers) statuses.add(a.get());

        assertEquals(List.of(200, 400), statuses.stream().sorted().toList());
        assertEquals(1, workspaces.count());
    }

    @Test
    void theOwnerEmailIsStoredInLowerCase() throws Exception {
        String email = "O" + UUID.randomUUID().toString().replace("-", "") + "@Test.com";
        assertEquals(200, onboard(email));
        assertTrue(users.findByEmail(email.toLowerCase()).isPresent());
    }
}
