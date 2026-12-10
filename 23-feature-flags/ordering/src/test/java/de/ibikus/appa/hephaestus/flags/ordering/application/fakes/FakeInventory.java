package de.ibikus.appa.hephaestus.flags.ordering.application.fakes;

import de.ibikus.appa.hephaestus.flags.ordering.application.port.out.InventoryPort;
import de.ibikus.appa.hephaestus.flags.ordering.domain.OrderLine;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Inventory port double: reserves everything unless told to fail with a given exception. Idempotent per order id,
 * like the real Inventory: a repeat returns the first reservation.
 */
public class FakeInventory implements InventoryPort {

    private RuntimeException failure;
    private final List<List<OrderLine>> reservations = new ArrayList<>();
    private final List<UUID> reservedOrderIds = new ArrayList<>();
    private final Map<UUID, UUID> reservationByOrder = new HashMap<>();
    private final Map<String, Integer> stock = new HashMap<>();
    private final List<String> availableCalls = new ArrayList<>();

    /** Available quantity of a SKU (default 7). */
    public void stock(String sku, int available) {
        stock.put(sku, available);
    }

    public List<String> availableCalls() {
        return availableCalls;
    }

    public void failWith(RuntimeException failure) {
        this.failure = failure;
    }

    public void succeed() {
        this.failure = null;
    }

    public List<List<OrderLine>> reservations() {
        return reservations;
    }

    /** The order id of every reserve call, repeats included. */
    public List<UUID> reservedOrderIds() {
        return reservedOrderIds;
    }

    @Override
    public UUID reserve(UUID orderId, List<OrderLine> lines) {
        if (failure != null) {
            throw failure;
        }
        reservations.add(lines);
        reservedOrderIds.add(orderId);
        return reservationByOrder.computeIfAbsent(orderId, id -> UUID.randomUUID());
    }

    @Override
    public int available(String sku) {
        if (failure != null) {
            throw failure;
        }
        availableCalls.add(sku);
        return stock.getOrDefault(sku, 7);
    }
}
