Feature: Inventory outage and logout

  Scenario: Ordering answers 503 with Retry-After within 5 seconds
    Given alice has logged in through Keycloak
    And the inventory service is stopped
    When alice places an order for 1 "HAMMER-01"
    Then the answer is 503
    And the answer has header "Retry-After: 5"
    And the answer came within 5 seconds

  Scenario: After the logout the session is gone
    Given alice has logged in through Keycloak
    When alice logs out
    Then the answer is 200
    When alice calls GET "/api/stock/ANVIL-01"
    Then the answer is 401
