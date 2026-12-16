Feature: The services trust only suitable tokens
  Inside the Compose network, bypassing the gateway: Inventory wants a token; a user token may not reserve stock; the
  service token of Ordering may, and is meant for Inventory only (audience).

  Scenario: Inventory without a token
    When "http://inventory:8080/api/stock/ANVIL-01" is called inside the Compose network without a token
    Then the answer inside the network is 401

  Scenario: A user token may not reserve stock
    Given a token for alice from the client "shop-cli"
    When a reservation is posted to "http://inventory:8080/api/reservations" inside the Compose network with the alice token
    Then the answer inside the network is 403

  Scenario: Ordering's service token reserves, but only at Inventory
    Given Ordering's service token from the client credentials grant
    When a reservation is posted to "http://inventory:8080/api/reservations" inside the Compose network with the service token
    Then the answer inside the network is 201
    When an order is posted to "http://ordering:8080/api/orders" inside the Compose network with the service token
    Then the answer inside the network is 401
