package io.github.auticad.retailapi.domain.weather;

import io.github.auticad.retailapi.domain.model.Store;

import java.util.Map;
import java.util.Optional;

/**
 * Coordinate delle cinque città dei negozi. Sono dati di configurazione, non del dominio:
 * il negozio sa in che città sta, non dove si trova la città sulla mappa.
 */
public final class StoreLocations {

    private static final Map<String, City> BY_CITY = Map.of(
            "Monza", new City("Monza", 45.58, 9.27),
            "Lissone", new City("Lissone", 45.61, 9.24),
            "Desio", new City("Desio", 45.62, 9.21),
            "Seregno", new City("Seregno", 45.65, 9.20),
            "Arcore", new City("Arcore", 45.63, 9.32));

    private StoreLocations() {
    }

    /** Vuoto se la città del negozio non è tra quelle note: il chiamante deve dirlo, non inventare coordinate. */
    public static Optional<City> forStore(Store store) {
        return Optional.ofNullable(BY_CITY.get(store.getCity()));
    }
}
