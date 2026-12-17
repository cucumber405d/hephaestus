Feature: Change data capture — the outbox through Debezium
  Ordering writes the request into an outbox table in the order's transaction; Debezium reads the table's changes
  and publishes them. Old rows are deleted by a cleanup, and those deletes must not reach the topic.

  Scenario: The connector runs and Connect flushes its offsets as configured
    Then the connector "ordering-outbox" runs its task
    And Kafka Connect flushes offsets every 10000 ms

  Scenario: Each quoted order is exactly one record, also after the outbox cleanup
    When a custom order for 5 "IRON-01" is placed
    Then the order status is ACCEPTED
    When a custom order for 1 "MITHRIL-01" is placed
    Then the order becomes REJECTED within 30 seconds
    When 15 seconds pass
    Then the connector "ordering-outbox" runs its task
    And each custom order of this scenario has exactly one record on "cdc.forge.requests"
    And the outbox table of ordering is empty
