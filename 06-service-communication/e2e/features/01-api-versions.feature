Feature: Inventory API versions through the gateway
  The gateway serves Inventory's stock API in versions chosen by a header. Version 1 is deprecated and shows only
  what is available; version 2 shows the whole stock; unknown versions are refused.

  Scenario: Version 1 is deprecated and shows only the available quantity
    When I call GET "/api/stock/ANVIL-01" with header "API-Version: 1"
    Then the answer is 200
    And the answer field "available" is "10"
    And the answer has no field "onHand"
    And the answer has header "Deprecation"
    And the answer has header "X-Gateway: hephaestus"

  Scenario: Version 2 shows the whole stock
    When I call GET "/api/stock/ANVIL-01" with header "API-Version: 2"
    Then the answer is 200
    And the answer field "onHand" is "10"

  Scenario: An unsupported version is refused
    When I call GET "/api/stock/ANVIL-01" with header "API-Version: 3"
    Then the answer is 400
