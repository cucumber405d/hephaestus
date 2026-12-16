Feature: Traffic weights between Inventory v1 and v2
  One HTTPRoute splits Inventory's traffic between its versions.

  Background:
    Given the probes run as gateway, ordering and drill, and one outside the mesh

  Scenario: All to v1, all to v2, back to v1
    When the inventory route sends 100 % to v1 and 0 % to v2
    Then 100 of 100 stock calls from the gateway reach v1
    When the inventory route sends 0 % to v1 and 100 % to v2
    Then 100 of 100 stock calls from the gateway reach v2
    When the inventory route sends 100 % to v1 and 0 % to v2
    Then 100 of 100 stock calls from the gateway reach v1
