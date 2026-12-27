package it.northleap.backend.controllers;

import it.northleap.backend.customers.CustomerPage;
import it.northleap.backend.customers.CustomerService;
import it.northleap.backend.customers.SimilarCustomer;
import it.northleap.backend.exceptions.BadRequestException;
import it.northleap.backend.security.Actor;
import it.northleap.backend.security.CurrentActor;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

// Niente @RequirePerm: il permesso si applica a ogni tipo, chi non ne ha nessuno riceve un elenco vuoto
@RestController
@RequestMapping("/api/customers")
@RequiredArgsConstructor
public class CustomerController {

    private final CustomerService customerService;

    @GetMapping
    public CustomerPage list(@CurrentActor Actor actor,
                             @RequestParam(required = false) String q,
                             @RequestParam(defaultValue = "all") String kind,
                             @RequestParam(required = false) String cursor,
                             @RequestParam(defaultValue = "50") String limit) {
        return customerService.list(actor, q, kind, cursor, number(limit));
    }

    @GetMapping("/similar")
    public List<SimilarCustomer> similar(@CurrentActor Actor actor,
                                         @RequestParam(required = false) String email,
                                         @RequestParam(required = false) String phone,
                                         @RequestParam(required = false) String vat,
                                         @RequestParam(required = false) String name,
                                         @RequestParam(required = false) String excludeId) {
        return customerService.similar(actor, email, phone, vat, name, id(excludeId));
    }

    private static UUID id(String text) {
        if (text == null || text.isEmpty()) {
            return null;
        }
        try {
            return UUID.fromString(text);
        } catch (IllegalArgumentException e) {
            throw new BadRequestException("Id non valido");
        }
    }

    // letto a mano: un parametro non convertibile finirebbe nel 500 generico
    private static int number(String limit) {
        try {
            return Integer.parseInt(limit);
        } catch (NumberFormatException e) {
            throw new BadRequestException("Limite non valido");
        }
    }
}
