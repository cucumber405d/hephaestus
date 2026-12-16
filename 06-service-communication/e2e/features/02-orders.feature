Feature: Orders through the gateway
  A client places orders through the gateway only. An order reserves stock; business errors come back as problem
  answers; the internal reservation API of Inventory is not reachable from outside.

  Scenario: An order is confirmed and reserves stock
    Given the availability of "ANVIL-01" is 10
    When I place an order for 2 "ANVIL-01"
    Then the order is confirmed
    And the availability of "ANVIL-01" is 8

  Scenario: An article out of stock
    When I place an order for 1 "TONGS-01"
    Then the order is refused with 409 naming "TONGS-01"

  Scenario: An unknown article
    When I place an order for 1 "NOPE-01"
    Then the order is refused with 422

  Scenario: The internal reservation API is hidden
    When I call POST "/api/reservations" with body:
      """
      {}
      """
    Then the answer is 404
