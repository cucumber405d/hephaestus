Feature: Login through Keycloak and the API as a customer
  The gateway is the BFF: it logs the browser in at Keycloak (Authorization Code + PKCE), keeps the tokens and gives
  the browser a session cookie; state-changing calls need the CSRF header.

  Scenario Outline: <user> logs in through the Keycloak form
    Given <user> has logged in through Keycloak

    Examples:
      | user  |
      | alice |
      | bob   |
      | admin |

  Scenario: API versions through the gateway
    Given alice has logged in through Keycloak
    When alice calls GET "/api/stock/ANVIL-01" with header "API-Version: 1"
    Then the answer is 200
    And the answer field "available" is "10"
    And the answer has no field "onHand"
    And the answer has header "Deprecation"
    And the answer has header "X-Gateway: hephaestus"
    When alice calls GET "/api/stock/ANVIL-01" with header "API-Version: 2"
    Then the answer field "onHand" is "10"
    When alice calls GET "/api/stock/ANVIL-01" with header "API-Version: 3"
    Then the answer is 400

  Scenario: An order needs the CSRF header and reserves stock
    Given alice has logged in through Keycloak
    When alice places an order for 2 "ANVIL-01" without the CSRF header
    Then the answer is 403
    When alice places an order for 2 "ANVIL-01"
    Then the answer is 201
    And the order is CONFIRMED for alice
    And the availability of "ANVIL-01" is 8 for alice

  Scenario: Business errors and the hidden internal API
    Given alice has logged in through Keycloak
    When alice places an order for 1 "TONGS-01"
    Then the order is refused with 409 naming "TONGS-01"
    When alice places an order for 1 "NOPE-01"
    Then the answer is 422
    When alice posts "{}" to "/api/reservations"
    Then the answer is 404
