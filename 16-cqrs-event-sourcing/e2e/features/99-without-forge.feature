Feature: Without Forge
  Runs last: the stopped forge-service is started again afterwards, but needs time to be ready.

  Scenario: Without Forge a custom order is refused at once
    Given the compose service "forge-service" is stopped
    When a custom order for 1 "IRON-01" is placed
    Then the order status is REJECTED
    And the rejection reason is "quote unavailable"
