package de.ibikus.appa.hephaestus.mesh.ordering.application.port.in;

import de.ibikus.appa.hephaestus.mesh.ordering.domain.Order;
import java.util.UUID;

public interface OrderQuery {

    Order get(UUID id);
}
