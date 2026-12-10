package de.ibikus.appa.hephaestus.flags.ordering.application.port.in;

import de.ibikus.appa.hephaestus.flags.ordering.domain.Order;
import java.util.UUID;

public interface OrderQuery {

    Order get(UUID id);
}
