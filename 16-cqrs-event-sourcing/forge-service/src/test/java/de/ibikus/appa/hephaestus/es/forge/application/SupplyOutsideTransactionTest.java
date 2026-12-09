package de.ibikus.appa.hephaestus.es.forge.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import de.ibikus.appa.hephaestus.es.forge.application.eventstore.ConcurrencyConflict;
import de.ibikus.appa.hephaestus.es.forge.domain.SupplyResult;
import de.ibikus.appa.hephaestus.es.forge.domain.material.MaterialEvent;
import de.ibikus.appa.hephaestus.es.forge.domain.material.MaterialState;
import de.ibikus.appa.hephaestus.es.forge.domain.workorder.WorkOrderDecider;
import de.ibikus.appa.hephaestus.es.forge.domain.workorder.WorkOrderEvent.WorkOrderRequested;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.AbstractPlatformTransactionManager;
import org.springframework.transaction.support.DefaultTransactionStatus;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * The supplier's HTTP call is not idempotent: inside the command's transaction a rollback (a concurrent writer, a
 * lost connection) threw away the StockReceived of goods that had come, and the retry ordered them again; the open
 * transaction also held its xid and delayed every projection (global review T2). The call runs outside any
 * transaction, the receipt commits on its own.
 */
class SupplyOutsideTransactionTest {

    static final String WO = "FW-1";
    final RecordingTransactions transactions = new RecordingTransactions();
    final WorkOrderRepository workOrders = mock(WorkOrderRepository.class);
    final MaterialRepository materials = mock(MaterialRepository.class);
    final Supplier supplier = mock(Supplier.class);
    final List<Integer> depthAtSupplierCall = new ArrayList<>();
    WorkOrders service;

    @BeforeEach
    void setUp() {
        var waiting = WorkOrderDecider.fold(List.of(new WorkOrderRequested(WO, UUID.randomUUID(), "IRON-01", 5)));
        when(workOrders.load(WO)).thenReturn(new WorkOrderRepository.Loaded(waiting, 1));
        var empty = new MaterialRepository.Loaded("IRON-01", MaterialState.INITIAL, 0);
        var stocked = new MaterialRepository.Loaded("IRON-01", new MaterialState(5), 1);
        when(materials.load("IRON-01")).thenReturn(empty, stocked);
        when(materials.save(any(), any(), anyMap())).thenReturn(stocked);
        when(supplier.order(anyString(), anyInt())).thenAnswer(call -> {
            depthAtSupplierCall.add(transactions.depth);
            return new SupplyResult.Delivered(5);
        });
        service = new WorkOrders(
                workOrders,
                materials,
                mock(WorkshopBoard.class),
                supplier,
                mock(Quotes.class),
                new TransactionTemplate(transactions));
    }

    @Test
    void theSupplierIsCalledOutsideAnyTransaction() {
        service.supplyOutsideTransaction(WO);

        assertThat(depthAtSupplierCall).containsExactly(0);
    }

    @Test
    void aDeliveryIsCommittedEvenWhenTheAllocationConflicts() {
        doThrow(new ConcurrencyConflict(WO, 1)).when(workOrders).save(eq(WO), any(), any(), anyMap());

        try {
            service.supplyOutsideTransaction(WO);
        } catch (ConcurrencyConflict expected) {
            // the allocation is retried on the next round; the receipt must not depend on it
        }

        verify(materials)
                .save(
                        any(),
                        argThat(events -> events.stream().anyMatch(e -> e instanceof MaterialEvent.StockReceived)),
                        anyMap());
        assertThat(transactions.committed).isGreaterThanOrEqualTo(1);
        assertThat(transactions.firstCommitBeforeFirstRollback).isTrue();
    }

    /** Counts nesting, commits and rollbacks; no database. */
    static final class RecordingTransactions extends AbstractPlatformTransactionManager {
        int depth;
        int committed;
        int rolledBack;
        boolean firstCommitBeforeFirstRollback;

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
            if (committed++ == 0 && rolledBack == 0) {
                firstCommitBeforeFirstRollback = true;
            }
        }

        @Override
        protected void doRollback(DefaultTransactionStatus status) {
            depth--;
            rolledBack++;
        }
    }
}
