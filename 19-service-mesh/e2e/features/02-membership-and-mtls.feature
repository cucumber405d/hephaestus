Feature: Mesh membership and STRICT mTLS
  Every pod of 19 is captured by ztunnel. Inside the mesh plaintext is refused (STRICT); only the gateway, the edge,
  accepts plaintext from outside (PERMISSIVE).

  Background:
    Given the probes run as gateway, ordering and drill, and one outside the mesh

  Scenario: Every pod is in the mesh
    Then every pod of gateway, ordering and inventory is in the mesh

  Scenario: Plaintext from outside the mesh to Ordering is refused
    # Ordering has no authorization policy: a refusal can only come from STRICT mTLS
    When the outside probe calls "http://ordering.hephaestus-19/api/orders/availability/BULK-01"
    Then the probe's connection is refused

  Scenario: The gateway is the PERMISSIVE edge
    When the outside probe calls "http://gateway.hephaestus-19/api/stock/ANVIL-01" with header "API-Version: 2"
    Then the probe gets 200
