Feature: Item cards with attributes that differ by category
  A sword has a blade length, an armor has plates. The same cards live in PostgreSQL (jsonb) and in MongoDB, and whoever
  uses the catalog must not notice which of the two it is.

  Scenario Outline: A card in <store> keeps the attributes of its category
    Given the catalog on <store>
    When a sword with a blade of 92.5 cm is put on offer for "120.50" EUR
    Then it is among the weapons with a blade between 90 and 95 cm
    But it is not among the weapons with a blade between 10 and 20 cm

    Examples:
      | store      |
      | PostgreSQL |
      | MongoDB    |

  Scenario Outline: <store>: an armor described by its blade is refused
    Given the catalog on <store>
    When an armor with a blade of 9 cm is put on offer
    Then the answer is 400
    And the answer is a problem detail

    Examples:
      | store      |
      | PostgreSQL |
      | MongoDB    |

  Scenario Outline: Two people change the same price in <store>
    Given the catalog on <store>
    And a sword with a blade of 92.5 cm is put on offer for "120.50" EUR
    When two people read its card
    And the first one changes the price to "99.00" EUR
    And the second one changes the price to "80.00" EUR
    Then the second one learns that the card has changed meanwhile
    And its price history is "120.50, 99.00"

    Examples:
      | store      |
      | PostgreSQL |
      | MongoDB    |
