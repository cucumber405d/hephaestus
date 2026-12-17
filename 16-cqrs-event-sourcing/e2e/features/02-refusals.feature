Feature: Refusals carry their reason

  Scenario: A material that cannot be delivered is refused by Forge after the quote
    When a custom order for 1 "MITHRIL-01" is placed
    Then the order becomes REJECTED within 30 seconds
    And the rejection reason is "material not deliverable: MITHRIL-01"

  Scenario: An unknown material is refused at once
    When a custom order for 1 "FOO" is placed
    Then the order status is REJECTED
    And the rejection reason is "unknown material: FOO"

  Scenario: A stock order needs no quote
    When a stock order for "HAMMER-01" is placed
    Then the order status is READY
