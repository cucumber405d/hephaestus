package de.ibikus.appa.hephaestus.advisor.assistant.adapter.out.workshop;

import de.ibikus.appa.hephaestus.advisor.assistant.WorkshopProperties;
import de.ibikus.appa.hephaestus.advisor.assistant.application.port.out.Baskets;
import de.ibikus.appa.hephaestus.advisor.assistant.domain.BasketLine;
import de.ibikus.appa.hephaestus.advisor.assistant.domain.OfferChangedException;
import de.ibikus.appa.hephaestus.advisor.assistant.domain.Proposal;
import de.ibikus.appa.hephaestus.advisor.assistant.domain.WorkshopUnavailableException;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;
import org.jspecify.annotations.Nullable;
import org.springframework.boot.http.client.ClientHttpRequestFactoryBuilder;
import org.springframework.boot.http.client.HttpClientSettings;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

@Component
class WorkshopBaskets implements Baskets {

    record Change(UUID changeId, String itemId, int quantity, BigDecimal expectedPrice) {}

    record Basket(List<BasketLine> items) {}

    record Problem(
            @Nullable String detail,
            @Nullable BigDecimal price,
            @Nullable Integer stock) {}

    private final RestClient workshop;

    WorkshopBaskets(RestClient.Builder builder, WorkshopProperties properties) {
        var settings = HttpClientSettings.defaults()
                .withConnectTimeout(properties.timeout())
                .withReadTimeout(properties.timeout());
        this.workshop = builder.baseUrl(properties.url())
                .requestFactory(ClientHttpRequestFactoryBuilder.detect().build(settings))
                .build();
    }

    @Override
    public List<BasketLine> put(Proposal proposal) {
        var change = new Change(proposal.id(), proposal.itemId(), proposal.quantity(), proposal.price());
        return basket(() -> workshop.post()
                .uri("/api/baskets/{id}/items", proposal.conversationId())
                .body(change)
                .retrieve()
                .body(Basket.class));
    }

    @Override
    public List<BasketLine> basket(UUID id) {
        return basket(
                () -> workshop.get().uri("/api/baskets/{id}", id).retrieve().body(Basket.class));
    }

    private static List<BasketLine> basket(Supplier<@Nullable Basket> request) {
        try {
            var basket = request.get();
            if (basket == null) {
                throw new RestClientException("empty answer");
            }
            return basket.items();
        } catch (HttpClientErrorException.Conflict e) {
            var problem = e.getResponseBodyAs(Problem.class);
            if (problem == null || problem.price() == null || problem.stock() == null) {
                throw new WorkshopUnavailableException("The workshop refuses without a reason", e);
            }
            throw new OfferChangedException(
                    problem.detail() == null ? "The offer has changed" : problem.detail(),
                    problem.price(),
                    problem.stock());
        } catch (RestClientException e) {
            throw new WorkshopUnavailableException("The workshop does not answer", e);
        }
    }
}
