package io.github.auticad.retailapi.domain.service;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class CommercialCalculatorTest {

    private static BigDecimal d(String v) {
        return new BigDecimal(v);
    }

    @Test
    void marginAndMarkupAreDifferentThings() {
        CommercialCalculator.Margin m = CommercialCalculator.margin(d("60"), d("100"));
        assertThat(m.amount()).isEqualByComparingTo("40.00");
        assertThat(m.marginPct()).isEqualByComparingTo("40.00");        // sul prezzo
        assertThat(m.markupPct()).isEqualByComparingTo("66.67");        // sul costo
    }

    @Test
    void zeroCostHasNoMarkup() {
        assertThat(CommercialCalculator.margin(d("0"), d("10")).markupPct()).isNull();
    }

    @Test
    void sellingBelowCostGivesANegativeMargin() {
        CommercialCalculator.Margin m = CommercialCalculator.margin(d("80"), d("60"));
        assertThat(m.amount()).isEqualByComparingTo("-20.00");
        assertThat(m.marginPct()).isEqualByComparingTo("-33.33");
    }

    @Test
    void priceForAGivenMarginRoundTrips() {
        CommercialCalculator.PriceFromMargin p = CommercialCalculator.priceForMargin(d("60"), d("40"));
        assertThat(p.price()).isEqualByComparingTo("100.00");
        assertThat(p.markupPct()).isEqualByComparingTo("66.67");
        assertThat(CommercialCalculator.margin(d("60"), p.price()).marginPct()).isEqualByComparingTo("40.00");
    }

    @Test
    void aHundredPercentMarginIsImpossible() {
        assertThatThrownBy(() -> CommercialCalculator.priceForMargin(d("60"), d("100"))).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> CommercialCalculator.priceForMargin(d("60"), d("-1"))).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void vatIsAddedToANetAmountAndExtractedFromAGrossOne() {
        CommercialCalculator.Vat add = CommercialCalculator.vat(d("100"), 22, true);
        assertThat(add.vat()).isEqualByComparingTo("22.00");
        assertThat(add.gross()).isEqualByComparingTo("122.00");
        CommercialCalculator.Vat extract = CommercialCalculator.vat(d("122"), 22, false);
        assertThat(extract.net()).isEqualByComparingTo("100.00");
        assertThat(extract.vat()).isEqualByComparingTo("22.00");
    }

    @Test
    void vatPartsAlwaysAddUpToTheGross() {
        CommercialCalculator.Vat v = CommercialCalculator.vat(d("19.99"), 10, false);
        assertThat(v.net().add(v.vat())).isEqualByComparingTo(v.gross());
    }

    @Test
    void onlyItalianVatRatesAreAccepted() {
        assertThatThrownBy(() -> CommercialCalculator.vat(d("100"), 21, true)).hasMessageContaining("non ammessa");
    }

    @Test
    void discountRoundsHalfUp() {
        CommercialCalculator.Discount x = CommercialCalculator.discount(d("19.99"), d("15"));
        assertThat(x.discount()).isEqualByComparingTo("3.00");         // 2,9985 -> 3,00
        assertThat(x.finalPrice()).isEqualByComparingTo("16.99");
    }

    @Test
    void discountLimitsAndAmountLimitsAreChecked() {
        assertThatThrownBy(() -> CommercialCalculator.discount(d("10"), d("101"))).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> CommercialCalculator.margin(d("-1"), d("10"))).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> CommercialCalculator.margin(d("1"), d("0"))).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> CommercialCalculator.margin(d("1"), d("10000001"))).isInstanceOf(IllegalArgumentException.class);
    }
}
