package edu.sga.people.domain;

/** Datos validados de una persona, listos para guardar. */
public record PersonDraft(String documentType, String documentNumber, String firstNames, String lastNames,
        String email, String phone, String category) {}
