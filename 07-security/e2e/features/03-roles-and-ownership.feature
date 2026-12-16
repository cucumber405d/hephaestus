Feature: Roles and ownership
  Customers order and see their own orders; smiths do not order; admins see every order but do not order.

  Scenario: Only the owner and an admin see an order; only customers order
    Given alice has logged in through Keycloak
    And bob has logged in through Keycloak
    And admin has logged in through Keycloak
    When alice places an order for 1 "ANVIL-01"
    Then the answer is 201
    When bob opens the order
    Then the answer is 404
    When admin opens the order
    Then the answer is 200
    When bob places an order for 1 "ANVIL-01"
    Then the answer is 403
    When admin places an order for 1 "ANVIL-01"
    Then the answer is 403
