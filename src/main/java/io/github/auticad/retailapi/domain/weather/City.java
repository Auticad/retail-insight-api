package io.github.auticad.retailapi.domain.weather;

import java.util.Objects;

/** Località di cui chiedere il meteo, con coordinate in gradi decimali. */
public record City(String name, double lat, double lon) {

    public City {
        Objects.requireNonNull(name, "nome obbligatorio");
        if (name.isBlank()) {
            throw new IllegalArgumentException("nome obbligatorio");
        }
        if (lat < -90 || lat > 90) {
            throw new IllegalArgumentException("latitudine fuori intervallo: " + lat);
        }
        if (lon < -180 || lon > 180) {
            throw new IllegalArgumentException("longitudine fuori intervallo: " + lon);
        }
    }
}
