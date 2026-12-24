package de.ibikus.appa.hephaestus.advisor.workshop.adapter.out.postgres;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import de.ibikus.appa.hephaestus.advisor.workshop.PostgresTestcontainers;
import de.ibikus.appa.hephaestus.advisor.workshop.application.port.out.Workshop;
import de.ibikus.appa.hephaestus.advisor.workshop.domain.BasketChange;
import de.ibikus.appa.hephaestus.advisor.workshop.domain.Category;
import de.ibikus.appa.hephaestus.advisor.workshop.domain.Item;
import de.ibikus.appa.hephaestus.advisor.workshop.domain.ItemNotFoundException;
import de.ibikus.appa.hephaestus.advisor.workshop.domain.ItemQuery;
import de.ibikus.appa.hephaestus.advisor.workshop.domain.OfferChangedException;
import java.math.BigDecimal;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;

@SpringBootTest
@Import(PostgresTestcontainers.class)
class JdbcWorkshopIT {

    @Autowired
    Workshop workshop;

    private final UUID basket = UUID.randomUUID();

    @Test
    void findsByTextCategoryAndPrice() {
        assertThat(workshop.find(new ItemQuery("Hammer", null, null, 10)))
                .extracting(Item::id)
                .contains("HA-301", "HA-302", "HA-303");
        assertThat(workshop.find(new ItemQuery("hammer", Category.TOOLS, new BigDecimal("30"), 10)))
                .extracting(Item::id)
                .containsExactly("HA-303");
        assertThat(workshop.find(new ItemQuery(null, Category.ARMOR, new BigDecimal("200"), 10)))
                .extracting(Item::id)
                .containsExactly("SC-221");
    }

    @Test
    void findsAnItemThatHasOnlySomeOfTheWords() {
        // a model likes to send the customer's whole wish; the item with more of the words comes first
        assertThat(workshop.find(new ItemQuery("Axt mit Stiel aus Esche", null, null, 3)))
                .extracting(Item::id)
                .first()
                .isEqualTo("AX-111");
        assertThat(workshop.find(new ItemQuery("Laserpointer", null, null, 3))).isEmpty();
        assertThat(workshop.find(new ItemQuery("%%% _", null, null, 3))).isEmpty();
    }

    @Test
    void sameChangeIdPutsOnce() {
        var change = change("SW-101", 1, "420.00");
        workshop.put(change);
        workshop.put(change);
        assertThat(workshop.basket(basket))
                .singleElement()
                .satisfies(line -> assertThat(line.quantity()).isEqualTo(1));
    }

    @Test
    void sameChangeIdInParallelPutsOnce() throws Exception {
        var change = change("SW-101", 1, "420.00");
        Callable<Boolean> put = () -> {
            workshop.put(change);
            return true;
        };
        try (var pool = Executors.newVirtualThreadPerTaskExecutor()) {
            for (var done :
                    pool.invokeAll(IntStream.range(0, 20).mapToObj(i -> put).toList())) {
                assertThat(done.get()).isTrue();
            }
        }
        assertThat(workshop.basket(basket))
                .singleElement()
                .satisfies(line -> assertThat(line.quantity()).isEqualTo(1));
    }

    @Test
    void changedPriceIsRefused() {
        assertThatThrownBy(() -> workshop.put(change("SW-101", 1, "1.00")))
                .isInstanceOfSatisfying(
                        OfferChangedException.class,
                        ex -> assertThat(ex.item().price()).isEqualByComparingTo("420.00"));
        assertThat(workshop.basket(basket)).isEmpty();
    }

    @Test
    void notEnoughStockIsRefusedAlsoWithWhatIsInTheBasket() {
        assertThatThrownBy(() -> workshop.put(change("SW-104", 1, "350.00"))).isInstanceOf(OfferChangedException.class);
        workshop.put(change("SW-101", 2, "420.00"));
        assertThatThrownBy(() -> workshop.put(change("SW-101", 2, "420.00"))).isInstanceOf(OfferChangedException.class);
        assertThat(workshop.basket(basket))
                .singleElement()
                .satisfies(line -> assertThat(line.quantity()).isEqualTo(2));
    }

    @Test
    void unknownItemIsRefused() {
        assertThatThrownBy(() -> workshop.put(change("XX-999", 1, "1.00"))).isInstanceOf(ItemNotFoundException.class);
    }

    private BasketChange change(String item, int quantity, String price) {
        return new BasketChange(UUID.randomUUID(), basket, item, quantity, new BigDecimal(price));
    }
}
