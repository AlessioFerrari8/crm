package it.northleap.backend.config;

// numerazione automatica del modulo: null nell'ObjectSpec = nessuna (il caso di quasi tutti i tipi)
public record NumberingSpec(String field, String prefix, boolean useYear, int padding, String separator) {
}
