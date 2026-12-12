package io.github.auticad.retailapi.web;

import io.github.auticad.retailapi.domain.service.CommercialCalculator;
import io.github.auticad.retailapi.web.ResultView.Pair;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

/**
 * Calcolatrice commerciale: margine, prezzo per un margine voluto, IVA e sconto. Nessun dato salvato e nessun modello:
 * sono formule, eseguite con BigDecimal (vedi {@link CommercialCalculator}). Un importo fuori dai limiti dà 400 con il motivo.
 */
@RestController
@RequestMapping("/api/calc")
public class CalculatorController {

    @GetMapping("/margin")
    public ResultView margin(@RequestParam BigDecimal cost, @RequestParam BigDecimal price) {
        CommercialCalculator.Margin m = CommercialCalculator.margin(cost, price);
        List<Pair> pairs = new ArrayList<>(List.of(Pair.eur("Margine in euro", m.amount()), Pair.pct("Margine sul prezzo", m.marginPct())));
        pairs.add(m.markupPct() == null ? Pair.text("Ricarico sul costo", "non calcolabile (costo zero)") : Pair.pct("Ricarico sul costo", m.markupPct()));
        return ResultView.pairs("Margine di un prodotto", pairs,
                "Il margine si misura sul prezzo di vendita, il ricarico sul costo: a parità di prodotto il ricarico è sempre più alto.");
    }

    @GetMapping("/price")
    public ResultView price(@RequestParam BigDecimal cost, @RequestParam BigDecimal margin) {
        CommercialCalculator.PriceFromMargin p = CommercialCalculator.priceForMargin(cost, margin);
        List<Pair> pairs = new ArrayList<>(List.of(Pair.eur("Prezzo di vendita", p.price()), Pair.eur("Margine in euro", p.marginAmount())));
        pairs.add(p.markupPct() == null ? Pair.text("Ricarico sul costo", "non calcolabile (costo zero)") : Pair.pct("Ricarico sul costo", p.markupPct()));
        return ResultView.pairs("Prezzo per un margine del " + margin.stripTrailingZeros().toPlainString() + "%", pairs,
                "Prezzo = costo ÷ (1 − margine). Aggiungere il margine al costo (ricarico) darebbe un margine più basso di quello voluto.");
    }

    @GetMapping("/vat")
    public ResultView vat(@RequestParam BigDecimal amount, @RequestParam(defaultValue = "22") int rate,
                          @RequestParam(defaultValue = "NET") String base) {
        boolean net = switch (base) {
            case "NET" -> true;
            case "GROSS" -> false;
            default -> throw ApiException.badRequest("base deve essere NET (importo senza IVA) oppure GROSS (importo con IVA)");
        };
        CommercialCalculator.Vat v = CommercialCalculator.vat(amount, rate, net);
        return ResultView.pairs((net ? "IVA da aggiungere" : "IVA da scorporare") + " al " + rate + "%", List.of(
                Pair.eur("Imponibile", v.net()), Pair.eur("IVA", v.vat()), Pair.eur("Totale con IVA", v.gross())),
                "Aliquote ammesse: 4%, 5%, 10%, 22%. Gli importi sono arrotondati al centesimo.");
    }

    @GetMapping("/discount")
    public ResultView discount(@RequestParam BigDecimal price, @RequestParam BigDecimal pct) {
        CommercialCalculator.Discount d = CommercialCalculator.discount(price, pct);
        return ResultView.pairs("Sconto del " + pct.stripTrailingZeros().toPlainString() + "%", List.of(
                Pair.eur("Sconto", d.discount()), Pair.eur("Prezzo finale", d.finalPrice())));
    }
}
