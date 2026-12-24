package de.ibikus.appa.hephaestus.advisor.workshop.adapter.in.web;

import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import de.ibikus.appa.hephaestus.advisor.workshop.PostgresTestcontainers;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

@SpringBootTest
@AutoConfigureMockMvc
@Import(PostgresTestcontainers.class)
class WorkshopControllerIT {

    @Autowired
    MockMvc mvc;

    private final String basket = "/api/baskets/" + UUID.randomUUID();

    @Test
    void putsAnItemIntoTheBasket() throws Exception {
        put("HA-301", "2", "68.00")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].itemId").value("HA-301"))
                .andExpect(jsonPath("$.items[0].name").value("Schmiedehammer"))
                .andExpect(jsonPath("$.items[0].quantity").value(2));
        mvc.perform(get(basket)).andExpect(status().isOk()).andExpect(jsonPath("$.items", hasSize(1)));
    }

    @Test
    void changedOfferIs409WithTheNewOne() throws Exception {
        put("HA-301", "1", "1.00")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.type").value("https://hephaestus.ibikus.de/problems/offer-changed"))
                .andExpect(jsonPath("$.price").value(68.00))
                .andExpect(jsonPath("$.stock").value(15));
    }

    @ParameterizedTest
    @ValueSource(strings = {"0", "-1", "100", "null"})
    void quantityOutsideOneTo99Is400(String quantity) throws Exception {
        put("HA-301", quantity, "68.00").andExpect(status().isBadRequest());
    }

    @Test
    void unknownItemIs404() throws Exception {
        put("XX-999", "1", "1.00").andExpect(status().isNotFound());
        mvc.perform(get("/api/items/XX-999")).andExpect(status().isNotFound());
        mvc.perform(get("/api/items/HA-301"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.stock").value(15));
    }

    private ResultActions put(String item, String quantity, String price) throws Exception {
        return mvc.perform(
                post(basket + "/items").contentType(MediaType.APPLICATION_JSON).content("""
                        {"changeId": "%s", "itemId": "%s", "quantity": %s, "expectedPrice": %s}
                        """.formatted(
                                UUID.randomUUID(), item, quantity, price)));
    }
}
