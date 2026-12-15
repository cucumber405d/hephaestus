package de.ibikus.appa.hephaestus.knative.inspector;

/** Entry point: the port comes from PORT (Knative sets it), 8080 otherwise. */
public final class Main {

    private Main() {}

    public static void main(String[] args) {
        int port = Integer.parseInt(System.getenv().getOrDefault("PORT", "8080"));
        InspectorServer.start(port, new Inspector());
        System.out.println("forge-inspector listening on " + port);
    }
}
