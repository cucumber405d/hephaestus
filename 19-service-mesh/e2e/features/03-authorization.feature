Feature: Authorization — L7 at the waypoint, L4 at ztunnel
  Who may call Inventory is decided by the caller's identity (its service account): HTTP methods and paths at the
  waypoint (L7), ports at ztunnel (L4).

  Background:
    Given the probes run as gateway, ordering and drill, and one outside the mesh

  Scenario: The gateway may read stock (L7 allows)
    When the gateway probe calls "http://inventory/api/stock/ANVIL-01" with header "API-Version: 2"
    Then the probe gets 200

  Scenario: The gateway may not reserve (L7 denies)
    When the gateway probe posts "{}" to "http://inventory/api/reservations"
    Then the probe gets 403

  Scenario: The drill may not read stock through the Service (L7 denies)
    When the drill probe calls "http://inventory/api/stock/ANVIL-01" with header "API-Version: 2"
    Then the probe gets 403

  Scenario: The drill may reach the fault port of a pod (L4 allows)
    When the drill probe calls "http://{inventory-v1}:8081/actuator/faults"
    Then the probe gets 200

  Scenario: Ordering may not reach the fault port (L4 denies)
    When the ordering probe calls "http://{inventory-v1}:8081/actuator/faults"
    Then the probe's connection is refused

  Scenario: Ordering may not bypass the waypoint (L4 denies)
    When the ordering probe calls "http://{inventory-v1}:8080/api/stock/ANVIL-01" with header "API-Version: 2"
    Then the probe's connection is refused
