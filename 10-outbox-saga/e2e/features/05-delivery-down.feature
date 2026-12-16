Feature: The order saga — a participant is down
  The orchestrator keeps a deadline per step and compensates when it passes; in a choreography nobody keeps a
  deadline, so the order waits until the participant is back.

  Scenario: Orchestration times out, choreography waits
    Given the compose service "delivery" is stopped
    When alice orders 1 "HAMMER-01" with the choreography saga
    And alice orders 1 "HAMMER-01" with the orchestration saga
    Then the orchestration order becomes REJECTED within 90 seconds
    And the orchestration order's rejection reason is "timeout at step delivery"
    And the choreography order is still PENDING
    When the delivery service is back
    Then the choreography order becomes CONFIRMED within 60 seconds
    And the orchestration order's history contains "DeliveryCancelled" within 30 seconds
