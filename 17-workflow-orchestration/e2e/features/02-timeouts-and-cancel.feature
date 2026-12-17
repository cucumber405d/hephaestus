Feature: Timeouts and cancelling
  A step that does not answer times out; its compensation waits until the participant is back. An order can be
  cancelled while a step is still in flight.

  Scenario: Delivery down: timeout at step delivery, compensated once Delivery is back
    Given the compose service "delivery" is stopped
    When alice places an order of 1 "HAMMER-01"
    Then the order's history contains "timeout at step delivery" within 50 seconds
    And the order's status is PENDING
    When the compose service "delivery" is started
    Then within 180 seconds GET "http://localhost:18083/actuator/health/readiness" answers 200
    And the order's status becomes REJECTED within 60 seconds
    And the order's history has "delivery cancelled"
    And the order's history has "stock released"
    And the order's history has "payment refunded"

  Scenario: Cancelled while Payment is slow, then refunded
    Given Payment answers after 6000 ms
    When alice places an order of 1 "HAMMER-01"
    And 2 seconds pass
    And the order is cancelled with the reason "changed my mind"
    Then the order's status becomes CANCELLED within 30 seconds
    And the order's reason is "cancelled: changed my mind"
    When the faults are removed
    Then the order's history contains "payment refunded" within 20 seconds
    And Payment holds the order's reservation as REFUNDED
