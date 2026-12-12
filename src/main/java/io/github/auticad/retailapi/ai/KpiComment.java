package io.github.auticad.retailapi.ai;

import java.util.List;

/** Output strutturato della voce 16: il modello compila i campi, Spring AI li converte in questo record. */
public record KpiComment(String sintesi, String tendenza, List<String> daVerificare) {

    public static final List<String> TENDENZE = List.of("crescita", "stabile", "calo");
}
