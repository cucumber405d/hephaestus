package de.ibikus.appa.hephaestus.mesh.ordering.application.port.in;

import de.ibikus.appa.hephaestus.mesh.ordering.domain.Order;
import de.ibikus.appa.hephaestus.mesh.ordering.domain.OrderLine;
import java.util.List;

public interface PlaceOrderUseCase {

    Order place(List<OrderLine> lines);
}
