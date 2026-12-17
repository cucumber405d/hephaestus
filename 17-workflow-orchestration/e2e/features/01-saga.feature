Feature: The order saga as a Temporal workflow
  The saga of 10, written as one workflow: payment, stock, delivery, and compensations in reverse order. A confirmed
  order waits at the step "receipt".

  Scenario: A paid, available and deliverable order is confirmed
    When alice places an order of 1 "ANVIL-01"
    Then the order's status becomes CONFIRMED within 20 seconds
    And Payment holds the order's reservation as RESERVED
    And Delivery holds the order's delivery as SCHEDULED
    And the workflow's live view shows CONFIRMED at step receipt

  Scenario: Over the credit limit: rejected, nothing to compensate
    When bob places an order of 1 "ANVIL-01"
    Then the order's status becomes REJECTED within 20 seconds
    And the order's reason is "credit limit exceeded"
    And the order's history has no "payment refunded"

  Scenario: Out of stock: rejected, the payment is refunded
    When alice places an order of 1 "TONGS-01"
    Then the order's status becomes REJECTED within 20 seconds
    And the order's history contains "payment refunded" within 10 seconds
    And the order's history has no "stock released"
    And Payment holds the order's reservation as REFUNDED

  Scenario: No courier: the stock is released and the payment refunded
    Given there is no courier for alice
    When alice places an order of 1 "HAMMER-01"
    Then the order's status becomes REJECTED within 20 seconds
    And the order's history contains "payment refunded" within 10 seconds
    And the order's history has "stock released"
    And the order's history has no "delivery cancelled"

  Scenario: One order for one Idempotency-Key
    When alice places an order of 1 "HAMMER-01" twice with the same Idempotency-Key
    Then the order's status becomes CONFIRMED within 20 seconds
