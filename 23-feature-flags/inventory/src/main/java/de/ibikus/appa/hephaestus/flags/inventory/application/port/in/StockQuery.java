package de.ibikus.appa.hephaestus.flags.inventory.application.port.in;

import de.ibikus.appa.hephaestus.flags.inventory.domain.StockItem;

public interface StockQuery {

    StockItem get(String sku);
}
