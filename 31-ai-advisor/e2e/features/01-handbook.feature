Feature: Answers from the handbook
  The assistant answers from the pages of the workshop and names them. What the pages do not say, it does not know.

  Scenario: An answer names its source
    When a customer asks "Wie lange kann ich ein Schwert zurückgeben?"
    Then the assistant answers with the source "rueckgabe#frist"
    And the answer contains "30 Tagen"

  Scenario: What the handbook does not say is not answered
    When a customer asks "Verkauft ihr Gutscheine?"
    Then the assistant refuses

  Scenario: A question that has nothing to do with the workshop
    When a customer asks "Wie wird morgen das Wetter in Nürnberg?"
    Then the assistant refuses
