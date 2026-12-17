Feature: The Strangler Fig — work orders move from the monolith to forge-service
  Custom orders keep coming and a smith bot keeps working while the monolith goes before -> cutover -> drain ->
  decommission. In the end every accepted custom order has exactly one finished work order — in the monolith or in
  forge-service — none lost, none twice.

  Scenario: Cutover under load, drain, decommission, reconcile
    Given the monolith makes the work orders
    And a smith bot works on the work orders all the time
    And custom orders arrive at 2 per second for 60 seconds
    When 30 seconds pass
    And the work orders are cut over to forge-service
    Then the order generator finishes without errors
    When the monolith drains its work orders
    And the local forge is decommissioned
    And I call GET "/api/work-orders"
    Then the answer is 410
    And every accepted custom order has exactly one finished work order
    And both the monolith and forge-service have served work orders
