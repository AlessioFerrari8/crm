package it.northleap.backend.customers;

import java.util.List;
import java.util.UUID;

// total conta tutti i clienti trovati, non solo quelli di questa pagina
public record CustomerPage(List<Item> items, String nextCursor, long total) {

    public record Item(UUID id, String objectKey, String title, String phone, String email, String city, String vat) {
    }
}
