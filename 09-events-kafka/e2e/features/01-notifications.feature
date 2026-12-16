Feature: Order events notify the customer
  Ordering publishes OrderPlaced to Kafka; the notification service consumes it. Events of one customer share a key,
  so they land in one partition and are handled in order.

  Scenario: An order notifies its customer
    When alice orders an anvil
    Then alice is notified 1 time within 30 seconds

  Scenario: Five orders of one customer are notified in their order
    When erin orders an anvil 5 times
    Then erin is notified 5 times within 30 seconds
    And erin's notifications come in the order of the orders
