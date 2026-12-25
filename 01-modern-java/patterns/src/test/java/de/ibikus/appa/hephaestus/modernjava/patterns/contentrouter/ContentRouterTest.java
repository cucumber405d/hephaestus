package de.ibikus.appa.hephaestus.modernjava.patterns.contentrouter;

import static de.ibikus.appa.hephaestus.modernjava.patterns.contentrouter.OrderMessageBuilder.anOrder;
import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class ContentRouterTest {

    private final List<OrderMessage> urgent = new ArrayList<>();
    private final List<OrderMessage> approval = new ArrayList<>();
    private final List<OrderMessage> ordinary = new ArrayList<>();

    private final ContentRouter<OrderMessage> router = ContentRouter.<OrderMessage>otherwise(ordinary::add)
            .when(OrderMessage::express, urgent::add)
            .when(message -> message.total().amount().intValue() >= 1000, approval::add);

    @Test
    void theContentDecidesTheChannel() {
        var express = anOrder().express().build();
        var expensive = anOrder().withTotal("2500.00").build();

        router.accept(express);
        router.accept(expensive);

        assertThat(urgent).containsExactly(express);
        assertThat(approval).containsExactly(expensive);
        assertThat(ordinary).isEmpty();
    }

    @Test
    void theFirstMatchingRuleWinsAndTheMessageIsNotDoubled() {
        var both = anOrder().express().withTotal("2500.00").build();

        router.accept(both);

        assertThat(urgent).containsExactly(both);
        assertThat(approval).isEmpty();
        assertThat(ordinary).isEmpty();
    }

    @Test
    void aMessageNoRuleKnowsIsNotLost() {
        var plain = anOrder().build();

        router.accept(plain);

        assertThat(ordinary).containsExactly(plain);
    }

    @Test
    void aNewRuleLeavesTheOldRouterAsItWas() {
        var bulk = new ArrayList<OrderMessage>();
        var extended = router.when(message -> message.pieces() == 1, bulk::add);

        router.accept(anOrder().build());
        extended.accept(anOrder().build());

        assertThat(ordinary).hasSize(1);
        assertThat(bulk).hasSize(1);
    }

    /** A router is a channel itself, so routers can be chained: the second one splits what the first one let through. */
    @Test
    void oneRouterCanFeedAnother() {
        var first = ContentRouter.<OrderMessage>otherwise(router).when(message -> message.pieces() > 1, ordinary::add);

        first.accept(anOrder().express().build());

        assertThat(urgent).hasSize(1);
    }
}
