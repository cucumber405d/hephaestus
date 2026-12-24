Feature: Baskets that live for a while
  A basket is worth a fast answer, but not a place in the main database: it lives in Valkey and disappears by itself.

  Scenario: Pieces added at the same time are all counted
    Given an empty basket
    When 50 people put 1 piece of the same item into it at the same time
    Then the basket holds 50 pieces

  Scenario: A basket nobody touches disappears
    Given an empty basket
    When 2 pieces are put into it
    Then the basket lives for 30 minutes more
    When its time has run out
    Then the basket is empty
