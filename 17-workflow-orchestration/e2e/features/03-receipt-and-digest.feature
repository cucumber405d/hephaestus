Feature: The receipt step and the digest schedule
  A confirmed order waits for the customer's receipt (on seconds here): a receipt closes it as RECEIVED; without one
  the workflow sends reminders at 10 s and 15 s and closes the order at 20 s. A schedule writes a digest.

  Scenario: The receipt closes the order; the closed workflow still answers its query
    When alice places an order of 1 "HAMMER-01"
    Then the order's status becomes CONFIRMED within 20 seconds
    When the customer confirms the receipt
    Then the order's status becomes RECEIVED within 10 seconds
    And the workflow's live view shows RECEIVED

  Scenario: Without a receipt: two reminders, then closed
    When alice places an order of 1 "HAMMER-01"
    Then the order's status becomes CONFIRMED within 20 seconds
    And the order's history contains "reminder 1 sent" within 15 seconds
    And the order's history contains "reminder 2 sent" within 10 seconds
    And the order's status becomes CLOSED within 15 seconds

  Scenario: The digest schedule writes a digest
    When the digest schedule is triggered
    Then a new digest is written within 20 seconds
