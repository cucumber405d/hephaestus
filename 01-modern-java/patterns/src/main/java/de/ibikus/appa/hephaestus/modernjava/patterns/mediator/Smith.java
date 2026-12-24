package de.ibikus.appa.hephaestus.modernjava.patterns.mediator;

/** Knows the foreman and nobody else. */
public final class Smith {

    private final String name;
    private final Foreman foreman;
    private boolean atAnvil;

    public Smith(String name, Foreman foreman) {
        this.name = name;
        this.foreman = foreman;
    }

    public void startWork() {
        foreman.anvilWanted(this);
    }

    public void finishWork() {
        if (!atAnvil) {
            throw new IllegalStateException(name + " has no anvil");
        }
        atAnvil = false;
        foreman.anvilReturned();
    }

    public boolean atAnvil() {
        return atAnvil;
    }

    void anvilAssigned() {
        atAnvil = true;
    }
}
