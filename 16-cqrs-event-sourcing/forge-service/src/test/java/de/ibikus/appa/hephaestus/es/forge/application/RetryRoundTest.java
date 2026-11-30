package de.ibikus.appa.hephaestus.es.forge.application;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import de.ibikus.appa.hephaestus.es.forge.domain.workorder.WorkOrderDecider;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/** One work order that cannot be supplied (any error) must not stop the retry for the others in the round. */
class RetryRoundTest {

    @Test
    void aFailingWorkOrderDoesNotStopTheRound() {
        var board = mock(WorkshopBoard.class);
        when(board.waitingForMaterial()).thenReturn(List.of("FW-broken", "FW-next"));
        var repository = mock(WorkOrderRepository.class);
        when(repository.load("FW-broken")).thenThrow(new IllegalStateException("cannot read this stream"));
        when(repository.load("FW-next"))
                .thenReturn(new WorkOrderRepository.Loaded(WorkOrderDecider.fold(List.of()), 0));
        var workOrders = new WorkOrders(
                repository,
                mock(MaterialRepository.class),
                board,
                mock(Supplier.class),
                mock(Quotes.class),
                new TransactionTemplate(mock(PlatformTransactionManager.class)));

        workOrders.retryWaitingForMaterial();

        verify(repository).load("FW-next");
    }
}
