Feature: A quoted custom order across gRPC and Avro, published by Debezium
  As in 14: Ordering asks Forge for a quote over gRPC and an accepted order comes back READY when the smith completes
  its work order — but the Avro request reaches Kafka through the outbox table and Debezium (Kafka Connect).

  Scenario: The schemas are registered with the BACKWARD rule
    Then the schema "cdc.forge.requests-value" has the compatibility rule "BACKWARD"

  Scenario: A custom order is quoted, made and READY
    When a custom order for 5 "IRON-01" is placed
    Then the order status is ACCEPTED
    And its price is 6000 cents and its lead time 3 days
    When the smith starts and completes the order's work order
    Then the order becomes READY within 30 seconds
