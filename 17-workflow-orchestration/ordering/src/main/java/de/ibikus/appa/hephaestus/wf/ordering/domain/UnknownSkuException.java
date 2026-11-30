package de.ibikus.appa.hephaestus.wf.ordering.domain;

/** An article the catalog does not sell. */
public class UnknownSkuException extends IllegalArgumentException {

    public UnknownSkuException(String sku) {
        super("unknown article " + sku);
    }
}
