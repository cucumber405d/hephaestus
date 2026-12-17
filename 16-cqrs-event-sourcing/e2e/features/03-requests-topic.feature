Feature: One request record per order
  Every quoted order produces exactly one request record on es.forge.requests.

  Scenario: Each quoted order is exactly one record
    When a custom order for 5 "IRON-01" is placed
    Then the order status is ACCEPTED
    When a custom order for 1 "MITHRIL-01" is placed
    Then the order becomes REJECTED within 30 seconds
    When 15 seconds pass
    Then each custom order of this scenario has exactly one record on "es.forge.requests"
