package de.ibikus.appa.hephaestus.wf.inventory.application;

import de.ibikus.appa.hephaestus.wf.inventory.domain.Reservation;
import de.ibikus.appa.hephaestus.wf.inventory.domain.Want;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Stock items and per-order reservations. Calls run inside the caller's transaction. */
public interface StockLedger {

    /** All lines or none; one reservation per order; repeated calls return the first outcome. */
    Reservation reserve(UUID orderId, List<Want> wants);

    /** Gives reserved stock back once; before any reservation it remembers the release. */
    boolean release(UUID orderId);

    Optional<String> status(UUID orderId);

    int reserved(String sku);
}
