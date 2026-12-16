Feature: Inventory outage
  When Inventory is down, Ordering answers quickly with 503 and tells the client when to retry, instead of hanging
  on timeouts.

  Scenario: Ordering answers 503 with Retry-After within 5 seconds
    Given the inventory service is stopped
    When I place an order for 1 "HAMMER-01"
    Then the answer is 503
    And the answer has header "Retry-After: 5"
    And the answer came within 5 seconds
