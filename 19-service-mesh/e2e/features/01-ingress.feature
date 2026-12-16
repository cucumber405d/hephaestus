Feature: The API through the ingress
  With the services in the mesh, a client sees the same API as without it.

  Scenario: Stock, availability, orders and the hidden internal API
    When I call GET "/api/stock/ANVIL-01" with header "API-Version: 2"
    Then the answer is 200
    And the availability of "BULK-01" is answered
    When I place an order for 1 "BULK-01"
    Then the answer is 201
    When I place an order for 1 "TONGS-01"
    Then the answer is 409
    When I call POST "/api/reservations" with body:
      """
      {}
      """
    Then the answer is 404
