package de.ibikus.appa.hephaestus.contracts.forge.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import de.ibikus.appa.hephaestus.contracts.forge.domain.SupplyResult;
import de.ibikus.appa.hephaestus.contracts.forge.domain.WorkOrder;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.AbstractPlatformTransactionManager;
import org.springframework.transaction.support.DefaultTransactionStatus;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * The supplier's HTTP call is not idempotent: inside the transaction that locked the work order and the material row,
 * a slow answer held both locks, and a rollback after the answer threw away goods the supplier had shipped, so the
 * retry ordered them again (global review T2, as in 16). The call runs outside any transaction; the receipt commits
 * on its own, before the allocation.
 */
class SupplyOutsideTransactionTest {

    final RecordingTransactions transactions = new RecordingTransactions();
    final WorkOrderStore store = mock(WorkOrderStore.class);
    final MaterialStock stock = mock(MaterialStock.class);
    final Supplier supplier = mock(Supplier.class);
    final WorkOrder waiting = WorkOrder.requested(UUID.randomUUID(), "IRON-01", 5);
    final List<Integer> depthAtSupplierCall = new ArrayList<>();
    WorkOrders service;

    @BeforeEach
    void setUp() {
        when(store.waitingForMaterial()).thenReturn(List.of(waiting.id()));
        when(store.lockWaitingForMaterial(waiting.id())).thenReturn(Optional.of(waiting));
        when(stock.lockOnHand("IRON-01")).thenReturn(0, 5);
        when(supplier.order(anyString(), anyInt())).thenAnswer(call -> {
            depthAtSupplierCall.add(transactions.depth);
            return new SupplyResult.Delivered(5);
        });
        doAnswer(call -> {
                    transactions.receiptPending = true;
                    return null;
                })
                .when(stock)
                .add("IRON-01", 5);
        service = new WorkOrders(
                store,
                stock,
                supplier,
                mock(Outcomes.class),
                mock(Quotes.class),
                new TransactionTemplate(transactions));
    }

    @Test
    void theSupplierIsCalledOutsideAnyTransaction() {
        service.retryWaitingForMaterial();

        assertThat(depthAtSupplierCall).containsExactly(0);
        verify(stock).take("IRON-01", 5);
        verify(store).materialReady(waiting.id());
    }

    @Test
    void aDeliveryIsCommittedEvenWhenTheAllocationFails() {
        doThrow(new IllegalStateException("deadlock detected")).when(stock).take("IRON-01", 5);

        try {
            service.retryWaitingForMaterial();
        } catch (IllegalStateException expected) {
            // the allocation is retried on the next round; the receipt must not depend on it
        }

        verify(stock).add("IRON-01", 5);
        assertThat(transactions.receiptCommitted).isTrue();
    }

    /** Counts nesting and records whether the transaction that received the goods committed; no database. */
    static final class RecordingTransactions extends AbstractPlatformTransactionManager {
        int depth;
        boolean receiptPending;
        boolean receiptCommitted;

        @Override
        protected Object doGetTransaction() {
            return new Object();
        }

        @Override
        protected void doBegin(Object transaction, TransactionDefinition definition) {
            depth++;
        }

        @Override
        protected void doCommit(DefaultTransactionStatus status) {
            depth--;
            if (receiptPending) {
                receiptCommitted = true;
                receiptPending = false;
            }
        }

        @Override
        protected void doRollback(DefaultTransactionStatus status) {
            depth--;
            receiptPending = false;
        }
    }
}
