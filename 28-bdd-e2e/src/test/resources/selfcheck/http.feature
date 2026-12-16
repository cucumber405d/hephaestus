Feature: HTTP steps (self-check against a stub)

  Background:
    Given the service runs at the stub

  Scenario: A versioned answer: fields and headers
    When I call GET "/api/stock/ANVIL-01" with header "API-Version: 1"
    Then the answer is 200
    And the answer field "available" is "10"
    And the answer has no field "onHand"
    And the answer has header "Deprecation"
    And the answer has header "Deprecation: true"

  Scenario: An unsupported version
    When I call GET "/api/stock/ANVIL-01" with header "API-Version: 3"
    Then the answer is 400

  Scenario: Time bounds measure the call
    When I call GET "/slow"
    Then the answer came within 3 seconds
    And the step "the answer came within 1 seconds" fails
