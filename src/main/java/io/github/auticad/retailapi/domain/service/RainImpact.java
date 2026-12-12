package io.github.auticad.retailapi.domain.service;

import java.math.BigDecimal;
import java.time.YearMonth;

/**
 * Incasso medio giornaliero di un negozio nei giorni di pioggia e in quelli asciutti, in un mese.
 * differencePct è la variazione dei giorni di pioggia rispetto a quelli asciutti; vale zero quando
 * il confronto non è calcolabile: controlla {@link #comparable()} prima di commentarla.
 */
public record RainImpact(String storeId, YearMonth month, int rainyDays, int dryDays,
                         BigDecimal avgRainyRevenue, BigDecimal avgDryRevenue, BigDecimal differencePct) {

    /** Servono almeno un giorno di pioggia e uno asciutto, altrimenti manca uno dei due termini del confronto. */
    public boolean comparable() {
        return rainyDays > 0 && dryDays > 0;
    }
}
