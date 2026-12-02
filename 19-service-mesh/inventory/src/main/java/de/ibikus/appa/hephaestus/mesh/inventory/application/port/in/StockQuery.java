package de.ibikus.appa.hephaestus.mesh.inventory.application.port.in;

import de.ibikus.appa.hephaestus.mesh.inventory.domain.StockItem;

public interface StockQuery {

    StockItem get(String sku);
}
