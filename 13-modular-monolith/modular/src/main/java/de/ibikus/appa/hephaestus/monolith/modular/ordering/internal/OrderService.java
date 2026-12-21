package de.ibikus.appa.hephaestus.monolith.modular.ordering.internal;

import de.ibikus.appa.hephaestus.monolith.modular.forge.WorkOrderRequested;
import de.ibikus.appa.hephaestus.monolith.modular.inventory.Inventory;
import de.ibikus.appa.hephaestus.monolith.modular.migration.ForgeRouting;
import de.ibikus.appa.hephaestus.monolith.modular.ordering.CustomerOrder;
import de.ibikus.appa.hephaestus.monolith.modular.ordering.OrderRequest;
import de.ibikus.appa.hephaestus.monolith.modular.ordering.Orders;
import de.ibikus.appa.hephaestus.monolith.modular.ordering.RemoteWorkOrderRequested;
import java.util.UUID;
import java.util.regex.Pattern;
import org.jspecify.annotations.Nullable;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * Accepts the order in ordering's schema and asks Forge by event — the transaction ends here, no supplier call
 * inside it. The answer comes back as an event too ({@link ForgeOutcomes}, {@link ForgeServiceOutcomes}).
 * During the Strangler Fig the target is chosen here, in this transaction, and fixed in the event's type.
 */
@Service
class OrderService implements Orders {

    /** Codes as in inventory.stock_item and forge.material: upper-case letters, digits and dashes, varchar(40). */
    static final Pattern CODE = Pattern.compile("[A-Z0-9][A-Z0-9-]{0,39}");

    static final int MAX_QUANTITY = 1000;

    private final JdbcClient jdbc;
    private final Inventory inventory;
    private final ApplicationEventPublisher events;
    private final ForgeRouting routing;

    OrderService(JdbcClient jdbc, Inventory inventory, ApplicationEventPublisher events, ForgeRouting routing) {
        this.jdbc = jdbc;
        this.inventory = inventory;
        this.events = events;
        this.routing = routing;
    }

    @Override
    @Transactional
    public UUID place(OrderRequest request) {
        validate(request);
        var id = UUID.randomUUID();
        jdbc.sql("""
                        insert into ordering.customer_order
                            (id, customer_id, sku, custom, material, quantity, status, created_at)
                        values (?, ?, ?, ?, ?, ?, 'ACCEPTED', clock_timestamp())""")
                .params(
                        id,
                        request.customerId(),
                        request.sku(),
                        request.isCustom(),
                        request.material(),
                        request.quantityOrOne())
                .update();
        // tag::routing[]
        if (request.isCustom() && routing.remote()) {
            events.publishEvent(new RemoteWorkOrderRequested(id, request.material(), request.quantityOrOne()));
        } else if (request.isCustom()) {
            events.publishEvent(new WorkOrderRequested(id, request.material(), request.quantityOrOne()));
        } else if (inventory.reserve(request.sku(), 1)) {
            markReady(id);
        } else {
            reject(id, "out of stock: " + request.sku());
        }
        // end::routing[]
        return id;
    }

    @Override
    public CustomerOrder get(UUID id) {
        return jdbc.sql("select id, status, reason from ordering.customer_order where id = ?")
                .param(id)
                .query(CustomerOrder.class)
                .optional()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "order " + id));
    }

    /**
     * Checked before anything is stored or asked (global review, item 8): a quantity below 1 would have raised forge's
     * stock, a missing material blocked decommissioning for good, and an {@code &} broke the supplier's XML.
     */
    private static void validate(OrderRequest request) {
        if (request.isCustom()) {
            requireCode("material", request.material());
            var quantity = request.quantityOrOne();
            if (quantity < 1 || quantity > MAX_QUANTITY) {
                throw invalid("quantity must be 1.." + MAX_QUANTITY);
            }
        } else {
            requireCode("sku", request.sku());
        }
    }

    private static void requireCode(String field, @Nullable String value) {
        if (value == null || !CODE.matcher(value).matches()) {
            throw invalid(field + " must be 1-40 upper-case letters, digits and dashes");
        }
    }

    private static ResponseStatusException invalid(String reason) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, reason);
    }

    /** Only from ACCEPTED: a repeated outcome (redelivery) changes nothing. */
    void markReady(UUID id) {
        jdbc.sql("update ordering.customer_order set status = 'READY' where id = ? and status = 'ACCEPTED'")
                .param(id)
                .update();
    }

    void reject(UUID id, String reason) {
        jdbc.sql("""
                        update ordering.customer_order set status = 'REJECTED', reason = ?
                        where id = ? and status = 'ACCEPTED'""").params(reason, id).update();
    }
}
