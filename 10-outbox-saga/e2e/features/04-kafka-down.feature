Feature: The order saga — Kafka down at order time
  Ordering writes the order and its first message in one transaction (the outbox). With Kafka down the order is
  still accepted; the message waits in the outbox and goes out when Kafka is back.

  Scenario: Orders are accepted while Kafka is down and complete when it is back
    Given the compose service "kafka" is stopped
    When alice orders 1 "HAMMER-01" with the choreography saga
    And alice orders 1 "HAMMER-01" with the orchestration saga
    Then the outbox holds at least 2 unsent publications
    When the compose service "kafka" is started
    Then the choreography order becomes CONFIRMED within 120 seconds
    And the orchestration order becomes CONFIRMED within 120 seconds
