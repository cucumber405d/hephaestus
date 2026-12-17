Feature: A quoted custom order across gRPC and Avro
  Ordering asks Forge for a quote over gRPC; an accepted order travels as an Avro request through Apicurio to
  forge-service, becomes a work order, and comes back READY when the smith completes it. The schemas evolve under the
  BACKWARD rule.

  Scenario: The schemas are registered with the BACKWARD rule
    Then the schema "forge.requests-value" has the compatibility rule "BACKWARD"

  Scenario: A custom order is quoted, made and READY
    When a custom order for 5 "IRON-01" is placed
    Then the order status is ACCEPTED
    And its price is 6000 cents and its lead time 3 days
    When the smith starts and completes the order's work order
    Then the order becomes READY within 30 seconds
