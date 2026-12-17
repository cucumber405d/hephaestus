Feature: The outbox and the timeout keep the trace
  An outbox message sent later, and a timeout that compensates, still belong to the saga's single trace.

  Scenario: Orders while Kafka is down complete later, each in one trace
    Given the compose service "kafka" is stopped
    When alice orders 1 "HAMMER-01" with the choreography saga
    And alice orders 1 "HAMMER-01" with the orchestration saga
    Then the outbox holds at least 2 unsent publications
    When the compose service "kafka" is started
    Then the choreography order becomes CONFIRMED within 120 seconds
    And the orchestration order becomes CONFIRMED within 120 seconds
    And the choreography order is one trace with spans of "delivery inventory ordering payment"
    And the orchestration order is one trace with spans of "delivery inventory ordering payment"

  Scenario: Orchestration times out inside its trace, choreography waits
    Given the compose service "delivery" is stopped
    When alice orders 1 "HAMMER-01" with the choreography saga
    And alice orders 1 "HAMMER-01" with the orchestration saga
    Then the orchestration order becomes REJECTED within 90 seconds
    And the orchestration order's rejection reason is "timeout at step delivery"
    And the timeout of the orchestration order is inside its single trace
    And Loki finds ordering's logs by the trace of the orchestration order
    And the choreography order is still PENDING
    When the delivery service is back
    Then the choreography order becomes CONFIRMED within 60 seconds
    And the orchestration order's history contains "DeliveryCancelled" within 30 seconds
