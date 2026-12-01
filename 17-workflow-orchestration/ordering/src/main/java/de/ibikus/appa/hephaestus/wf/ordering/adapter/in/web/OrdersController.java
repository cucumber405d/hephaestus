package de.ibikus.appa.hephaestus.wf.ordering.adapter.in.web;

import de.ibikus.appa.hephaestus.wf.ordering.application.HistoryEntry;
import de.ibikus.appa.hephaestus.wf.ordering.application.OrderFlows;
import de.ibikus.appa.hephaestus.wf.ordering.application.OrderService;
import de.ibikus.appa.hephaestus.wf.ordering.domain.OrderLine;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

/** Orders: place (202, the saga runs in Temporal), read, confirm the receipt, cancel, ask the workflow itself. */
@RestController
class OrdersController {

    private final OrderService orders;

    OrdersController(OrderService orders) {
        this.orders = orders;
    }

    @PostMapping("/api/orders")
    ResponseEntity<Placed> place(
            @Valid @RequestBody PlaceOrder request,
            @RequestHeader(name = "Idempotency-Key", required = false) String idempotencyKey) {
        var order = orders.place(
                request.customerId(),
                request.lines().stream()
                        .map(line -> new OrderLine(line.sku(), line.quantity()))
                        .toList(),
                idempotencyKey);
        var location = ServletUriComponentsBuilder.fromCurrentRequest()
                .path("/{id}")
                .buildAndExpand(order.id())
                .toUri();
        return ResponseEntity.accepted()
                .location(location)
                .body(new Placed(order.id(), order.status().name(), order.amount()));
    }

    @GetMapping("/api/orders/{id}")
    OrderView get(@PathVariable UUID id) {
        var order = orders.find(id);
        return new OrderView(
                order.id(),
                order.customerId(),
                order.status().name(),
                order.amount(),
                order.reason(),
                order.lines(),
                orders.history(id));
    }

    @PostMapping("/api/orders/{id}/receipt")
    ResponseEntity<Void> receipt(@PathVariable UUID id) {
        orders.confirmReceipt(id);
        return ResponseEntity.accepted().build();
    }

    @PostMapping("/api/orders/{id}/cancel")
    ResponseEntity<Void> cancel(@PathVariable UUID id, @Valid @RequestBody(required = false) CancelRequest request) {
        orders.cancel(id, request == null ? null : request.reason());
        return ResponseEntity.accepted().build();
    }

    @GetMapping("/api/orders/{id}/live")
    OrderFlows.Live live(@PathVariable UUID id) {
        return orders.live(id);
    }

    record PlaceOrder(
            @NotNull @Pattern(regexp = "[A-Za-z0-9-]{1,64}") String customerId,
            @NotEmpty List<@Valid LineRequest> lines) {}

    record LineRequest(@NotNull String sku, @Min(1) int quantity) {}

    /** The reason ends up in varchar(200) columns, prefixed by "cancelled: ". */
    record CancelRequest(@Size(max = 150) String reason) {}

    record Placed(UUID id, String status, BigDecimal amount) {}

    record OrderView(
            UUID id,
            String customerId,
            String status,
            BigDecimal amount,
            String reason,
            List<OrderLine> lines,
            List<HistoryEntry> history) {}
}
