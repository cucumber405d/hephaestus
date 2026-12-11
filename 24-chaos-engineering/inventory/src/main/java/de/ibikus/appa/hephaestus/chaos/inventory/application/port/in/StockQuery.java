package de.ibikus.appa.hephaestus.chaos.inventory.application.port.in;

import de.ibikus.appa.hephaestus.chaos.inventory.domain.StockItem;

public interface StockQuery {

    StockItem get(String sku);
}
