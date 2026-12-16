Feature: Anonymous access
  Without a session the API refuses; a browser page is sent to the login, a script (fetch) gets 401.

  Scenario: The API refuses anonymous calls
    When I call GET "/api/stock/ANVIL-01"
    Then the answer is 401

  Scenario: A page is sent to the login, a fetch gets 401
    When I call GET "/me" with header "Accept: text/html"
    Then the answer is 302
    When I call GET "/me"
    Then the answer is 401
