package io.github.auticad.retailapi.ai;

/** Output strutturato della bozza di avviso: il modello compila i campi, Spring AI li converte in questo record. */
public record NoticeDraft(String title, String body) {
}
