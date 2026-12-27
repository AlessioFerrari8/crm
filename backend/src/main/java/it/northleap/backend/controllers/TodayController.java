package it.northleap.backend.controllers;

import it.northleap.backend.security.Actor;
import it.northleap.backend.security.CurrentActor;
import it.northleap.backend.services.today.TodayBlock;
import it.northleap.backend.services.today.TodayResponse;
import it.northleap.backend.services.today.TodayService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

// Niente @RequirePerm: i permessi li applica ogni blocco al suo tipo, chi non ne ha nessuno riceve una pagina vuota
@RestController
@RequestMapping("/api/today")
@RequiredArgsConstructor
public class TodayController {

    private final TodayService todayService;

    @GetMapping
    public TodayResponse today(@CurrentActor Actor actor) {
        return todayService.today(actor, todayService.now());
    }

    @GetMapping("/{key}")
    public TodayBlock list(@CurrentActor Actor actor, @PathVariable String key) {
        return todayService.list(key, actor, todayService.now());
    }
}
