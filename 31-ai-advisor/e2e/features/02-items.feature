Feature: Buying takes a person
  The assistant sees items and stock through tools that only read. It may propose a purchase; the basket is filled by the
  customer's own confirmation.

  Scenario: The price comes from the workshop
    When a customer asks "Habt ihr einen Schmiedehammer, und was kostet er?"
    Then the assistant names the item "HA-301" for 68.00 EUR
    And nothing is proposed

  Scenario: Nothing is in the basket before the confirmation
    When a customer asks "Legen Sie mir zwei Schmiedehämmer in den Warenkorb."
    Then 2 pieces of "HA-301" are proposed
    But the customer's basket is empty
    When the customer confirms the proposal
    Then 2 pieces of "HA-301" are in the customer's basket

  Scenario: Confirming twice buys once
    Given a customer asks "Legen Sie mir zwei Schmiedehämmer in den Warenkorb."
    When the customer confirms the proposal
    And the customer confirms the proposal
    Then 2 pieces of "HA-301" are in the customer's basket
