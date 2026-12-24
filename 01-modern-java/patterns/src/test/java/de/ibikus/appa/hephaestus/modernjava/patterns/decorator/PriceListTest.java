package de.ibikus.appa.hephaestus.modernjava.patterns.decorator;

import static org.assertj.core.api.Assertions.assertThat;

import de.ibikus.appa.hephaestus.modernjava.java16.Money;
import org.junit.jupiter.api.Test;

class PriceListTest {

    private static final PriceList BASE = product -> Money.eur("100.00");
    private static final Money SHIPPING = Money.eur("10.00");

    @Test
    void theOrderOfTheWrappersChangesTheResult() {
        PriceList shippingInFull = new WithShipping(new Discounted(BASE, 20), SHIPPING);
        PriceList shippingDiscountedToo = new Discounted(new WithShipping(BASE, SHIPPING), 20);

        assertThat(shippingInFull.priceOf("sword")).isEqualTo(Money.eur("90.00"));
        assertThat(shippingDiscountedToo.priceOf("sword")).isEqualTo(Money.eur("88.00"));
    }

    @Test
    void theSameWrapperCanBeAppliedTwice() {
        assertThat(new Discounted(new Discounted(BASE, 20), 20).priceOf("sword"))
                .isEqualTo(Money.eur("64.00"));
    }

    @Test
    void theWrappedPriceListIsNotChanged() {
        new Discounted(BASE, 20).priceOf("sword");

        assertThat(BASE.priceOf("sword")).isEqualTo(Money.eur("100.00"));
    }

    @Test
    void theInnerListIsAskedForTheSameProduct() {
        PriceList byName = product -> product.equals("sword") ? Money.eur("50.00") : Money.eur("1.00");

        assertThat(new WithShipping(new Discounted(byName, 50), SHIPPING).priceOf("sword"))
                .isEqualTo(Money.eur("35.00"));
    }
}
