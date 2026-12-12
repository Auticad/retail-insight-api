package io.github.auticad.retailapi.web;

import io.github.auticad.retailapi.activity.ActivityLog;
import io.github.auticad.retailapi.data.SalesStore;
import io.github.auticad.retailapi.domain.model.PerishableProduct;
import io.github.auticad.retailapi.domain.model.Product;
import io.github.auticad.retailapi.domain.pricing.Bundle;
import io.github.auticad.retailapi.domain.pricing.BuyXPayY;
import io.github.auticad.retailapi.domain.pricing.PercentOffPromo;
import io.github.auticad.retailapi.domain.pricing.Promotion;
import io.github.auticad.retailapi.domain.pricing.PromotionCalculator;
import io.github.auticad.retailapi.domain.service.KpiCalculator;
import io.github.auticad.retailapi.web.ResultView.Column;
import io.github.auticad.retailapi.web.ResultView.Pair;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Voci 1, 2, 3, 9 e 10: catalogo, KPI di un prodotto, sconto sullo scontrino, simulatore di promozioni, vendita al banco. */
@RestController
@RequestMapping("/api")
@Validated
public class CatalogController {

    private final SalesStore store;

    private final ActivityLog activity;

    public CatalogController(SalesStore store, ActivityLog activity) {
        this.activity = activity;
        this.store = store;
    }

    /** Voce 1 */
    @GetMapping("/catalog")
    public ResultView catalog() {
        LocalDate today = store.today();
        List<Map<String, Object>> rows = new ArrayList<>();
        for (Product p : store.products().findAll()) {
            rows.add(ResultView.row("sku", p.getSku(), "name", p.getName(), "category", p.getCategory(),
                    "listPrice", p.getPrice(), "priceToday", p.priceOn(today),
                    "marginPct", KpiCalculator.marginePercentuale(p), "stock", p.getStock(),
                    "note", p instanceof PerishableProduct pp ? "scade " + pp.getExpiry() : ""));
        }
        return ResultView.table("Catalogo prodotti al " + today, List.of(
                Column.text("sku", "SKU"), Column.text("name", "Nome"), Column.text("category", "Categoria"),
                Column.eur("listPrice", "Listino"), Column.eur("priceToday", "Oggi"),
                Column.pct("marginPct", "Margine %"), Column.integer("stock", "Scorte"), Column.text("note", "Note")), rows);
    }

    /** Voce 2 */
    @GetMapping("/products/{sku}/kpi")
    public ResultView kpi(@PathVariable @Pattern(regexp = "[A-Za-z0-9-]{1,20}") String sku,
                          @RequestParam @Min(1) @Max(1_000_000) int quantity) {
        Product p = product(sku);
        return ResultView.pairs("KPI di " + p.getSku() + " per " + quantity + " pezzi", List.of(
                Pair.text("Prodotto", p.describe()),
                Pair.eur("Fatturato", KpiCalculator.fatturato(p, quantity)),
                Pair.eur("Margine", KpiCalculator.margine(p, quantity)),
                Pair.pct("Margine %", KpiCalculator.marginePercentuale(p)),
                Pair.eur("Valore del magazzino (al costo)", p.stockValue())));
    }

    /** Voce 3 */
    @GetMapping("/discount")
    public ResultView discount(@RequestParam BigDecimal amount) {
        if (amount.signum() < 0 || amount.compareTo(new BigDecimal("1000000")) > 0) {
            throw ApiException.badRequest("l'importo deve essere compreso tra 0 e 1.000.000 €");
        }
        int pct = KpiCalculator.scontoPercentuale(amount);
        BigDecimal discount = KpiCalculator.importoSconto(amount, pct);
        return ResultView.pairs("Sconto sullo scontrino", List.of(
                Pair.eur("Importo", amount), Pair.integer("Fascia di sconto (%)", pct),
                Pair.eur("Sconto", discount), Pair.eur("Da pagare", amount.subtract(discount))));
    }

    /** Voce 9 */
    @GetMapping("/promotions/simulate")
    public ResultView promotions(@RequestParam @Pattern(regexp = "[A-Za-z0-9-]{1,20}") String sku,
                                 @RequestParam @Min(1) @Max(1_000) int quantity) {
        Product p = product(sku);
        BigDecimal price = p.priceOn(store.today());
        if (price.signum() == 0) {
            throw new ApiException(org.springframework.http.HttpStatus.CONFLICT, "Prodotto scaduto: non vendibile.");
        }
        List<Promotion> promos = List.of(new PercentOffPromo(20), new BuyXPayY(3, 2),
                new Bundle(2, price.multiply(new BigDecimal("1.70")).setScale(2, RoundingMode.HALF_UP)));
        List<Map<String, Object>> rows = new ArrayList<>();
        rows.add(ResultView.row("promo", "Senza promozione", "total", price.multiply(BigDecimal.valueOf(quantity)), "saving", BigDecimal.ZERO));
        for (Promotion promo : promos) {
            rows.add(ResultView.row("promo", promo.label(), "total", PromotionCalculator.total(promo, quantity, price),
                    "saving", PromotionCalculator.saving(promo, quantity, price)));
        }
        String best = promos.stream().min(Comparator.comparing(pr -> PromotionCalculator.total(pr, quantity, price)))
                .map(Promotion::label).orElse("-");
        return ResultView.table(p.describe() + ", " + quantity + " pezzi a " + String.format(Locale.ITALY, "%,.2f €", price),
                List.of(Column.text("promo", "Promozione"), Column.eur("total", "Totale"), Column.eur("saving", "Risparmio")),
                rows, "Promozione più conveniente: " + best);
    }

    public record SaleRequest(@NotBlank @Pattern(regexp = "[A-Za-z0-9-]{1,20}") String sku, @Min(1) @Max(1_000) int quantity) {
    }

    /** Voce 10: modifica le scorte in memoria, riservata agli amministratori. */
    @PostMapping("/pos/sale")
    @PreAuthorize("hasRole('ADMIN')")
    public ResultView sell(@Valid @RequestBody SaleRequest request, Authentication auth) {
        synchronized (store.products()) {              // Product.sell non è thread-safe: una vendita alla volta
            Product p = product(request.sku());
            BigDecimal price = p.priceOn(store.today());
            if (price.signum() == 0) {
                throw new ApiException(org.springframework.http.HttpStatus.CONFLICT, "Prodotto scaduto: non vendibile.");
            }
            p.sell(request.quantity());                // InsufficientStockException -> 409
            activity.record(auth.getName(), ActivityLog.SALE, request.quantity() + " x " + p.getSku());
            return ResultView.pairs("Vendita registrata", List.of(
                    Pair.text("Prodotto", p.getSku() + " " + p.getName()),
                    Pair.eur("Incasso", price.multiply(BigDecimal.valueOf(request.quantity()))),
                    Pair.integer("Scorte rimaste", p.getStock())),
                    "Le scorte sono in memoria: tornano ai valori iniziali al riavvio dell'applicazione.");
        }
    }

    private Product product(String sku) {
        return store.products().findById(sku.toUpperCase(Locale.ROOT))
                .orElseThrow(() -> ApiException.notFound("SKU sconosciuto: " + sku));
    }
}
