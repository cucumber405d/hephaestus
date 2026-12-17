Feature: Forge's state is its event journal
  A custom order is quoted over gRPC and made in forge-service, whose work orders are event-sourced: one smith takes a
  work order, projections are folds of the journal, and stock can be read as it was at any moment.

  Scenario: The schemas are registered with the BACKWARD rule
    Then the schema "es.forge.requests-value" has the compatibility rule "BACKWARD"

  Scenario: One smith makes the order; the projections and the ledger follow the journal
    Given the moment before the first order is noted
    When a custom order for 5 "IRON-01" is placed
    Then the order status is ACCEPTED
    And its price is 6000 cents and its lead time 3 days
    And the order's work order cannot be started without a smith
    When smith anna starts the work order
    Then smith brokk cannot start it too
    When the work order is completed
    Then the order becomes READY within 30 seconds
    And the projections "workshop-board, smith-load, stock-ledger" reach the journal head without errors within 30 seconds
    And smith anna has 1 done in the smith-load projection
    And the stock ledger of "IRON-01" equals the fold of the journal
    And the stock of "IRON-01" before the first order was 20
