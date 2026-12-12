package io.github.auticad.retailapi.domain.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Set;

/**
 * La calcolatrice commerciale: margine e ricarico, prezzo da un margine voluto, IVA, sconto in percentuale.
 * Tutto in {@link BigDecimal}, arrotondato a due decimali per eccesso da 0,5 in su (HALF_UP): gli importi in euro
 * non si calcolano mai con double. Le funzioni sono pure, senza stato né accesso al database.
 */
public final class CommercialCalculator {

    /** Aliquote IVA italiane ammesse: 4% (beni di prima necessità), 5%, 10%, 22% (ordinaria). */
    public static final Set<Integer> VAT_RATES = Set.of(4, 5, 10, 22);

    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);
    private static final BigDecimal MAX_AMOUNT = new BigDecimal("10000000");

    private CommercialCalculator() {
    }

    /** Margine in euro, margine sul prezzo (quanto resta di ogni euro incassato) e ricarico sul costo (quanto si aggiunge al costo). */
    public record Margin(BigDecimal amount, BigDecimal marginPct, BigDecimal markupPct) {
    }

    public record PriceFromMargin(BigDecimal price, BigDecimal marginAmount, BigDecimal markupPct) {
    }

    public record Vat(BigDecimal net, BigDecimal vat, BigDecimal gross) {
    }

    public record Discount(BigDecimal discount, BigDecimal finalPrice) {
    }

    /**
     * @param cost  costo di acquisto, da 0 a 10 milioni
     * @param price prezzo di vendita, maggiore di zero
     * @throws IllegalArgumentException se un importo è fuori dai limiti
     */
    public static Margin margin(BigDecimal cost, BigDecimal price) {
        amount(cost, "costo", true);
        amount(price, "prezzo", false);
        BigDecimal amount = price.subtract(cost);
        BigDecimal marginPct = amount.multiply(HUNDRED).divide(price, 2, RoundingMode.HALF_UP);
        BigDecimal markupPct = cost.signum() == 0 ? null : amount.multiply(HUNDRED).divide(cost, 2, RoundingMode.HALF_UP);
        return new Margin(money(amount), marginPct, markupPct);
    }

    /**
     * Il prezzo che dà il margine voluto sul prezzo stesso: prezzo = costo / (1 - margine). Con un margine del 40%
     * un costo di 60 € richiede un prezzo di 100 €: il ricarico sul costo è del 66,67%, non del 40%.
     *
     * @param marginPct margine desiderato, da 0 incluso a 100 escluso
     */
    public static PriceFromMargin priceForMargin(BigDecimal cost, BigDecimal marginPct) {
        amount(cost, "costo", true);
        if (marginPct == null || marginPct.signum() < 0 || marginPct.compareTo(HUNDRED) >= 0) {
            throw new IllegalArgumentException("il margine deve essere da 0% a meno di 100%");
        }
        BigDecimal price = cost.divide(BigDecimal.ONE.subtract(marginPct.divide(HUNDRED, 10, RoundingMode.HALF_UP)), 2, RoundingMode.HALF_UP);
        BigDecimal amount = price.subtract(cost);
        BigDecimal markup = cost.signum() == 0 ? null : amount.multiply(HUNDRED).divide(cost, 2, RoundingMode.HALF_UP);
        return new PriceFromMargin(price, money(amount), markup);
    }

    /**
     * @param amount     importo di partenza
     * @param ratePct    aliquota: una di {@link #VAT_RATES}
     * @param amountIsNet true se l'importo è al netto dell'IVA (si calcola il lordo), false se è già comprensivo (si scorpora)
     */
    public static Vat vat(BigDecimal amount, int ratePct, boolean amountIsNet) {
        amount(amount, "importo", true);
        if (!VAT_RATES.contains(ratePct)) {
            throw new IllegalArgumentException("aliquota IVA non ammessa: " + ratePct + " (ammesse 4, 5, 10, 22)");
        }
        BigDecimal rate = BigDecimal.valueOf(ratePct);
        if (amountIsNet) {
            BigDecimal vat = money(amount.multiply(rate).divide(HUNDRED, 4, RoundingMode.HALF_UP));
            return new Vat(money(amount), vat, money(amount).add(vat));
        }
        BigDecimal net = amount.multiply(HUNDRED).divide(HUNDRED.add(rate), 2, RoundingMode.HALF_UP);
        return new Vat(net, money(amount).subtract(net), money(amount));
    }

    /** @param pct sconto da 0 a 100 */
    public static Discount discount(BigDecimal price, BigDecimal pct) {
        amount(price, "prezzo", true);
        if (pct == null || pct.signum() < 0 || pct.compareTo(HUNDRED) > 0) {
            throw new IllegalArgumentException("lo sconto deve essere da 0% a 100%");
        }
        BigDecimal discount = money(price.multiply(pct).divide(HUNDRED, 4, RoundingMode.HALF_UP));
        return new Discount(discount, money(price).subtract(discount));
    }

    private static BigDecimal money(BigDecimal value) {
        return value.setScale(2, RoundingMode.HALF_UP);
    }

    private static void amount(BigDecimal value, String name, boolean zeroAllowed) {
        if (value == null) {
            throw new IllegalArgumentException(name + " obbligatorio");
        }
        if (value.signum() < 0 || (!zeroAllowed && value.signum() == 0) || value.compareTo(MAX_AMOUNT) > 0) {
            throw new IllegalArgumentException(name + " deve essere " + (zeroAllowed ? "da 0" : "maggiore di 0") + " a 10.000.000 €");
        }
    }
}
