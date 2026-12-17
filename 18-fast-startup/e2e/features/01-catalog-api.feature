Feature: The same catalog API in every start variant
  The catalog of 02 runs as a JVM, with AOT, with Spring AOT and as a native image. A native image that built but
  breaks on a reflective path fails here, not later in a benchmark. The runner is started once per variant.

  Scenario: Categories, items, conditional requests, merge patch and search
    When a category "tools" is created
    And an item "anvil" for "120.00" EUR is created in it with an Idempotency-Key
    Then the same request again returns the same item
    When the item is read
    Then reading it again with its ETag answers 304
    When the item is renamed to "anvil xl" with a merge patch and its ETag
    Then a search in its category for "xl" from a price of 100 finds it

  Scenario: An unknown item is a problem detail
    When I call GET "/api/items/00000000-0000-4000-8000-000000000000"
    Then the answer is 404
    And the answer is a problem detail

  Scenario: The contract is served
    When I call GET "/catalog-api.yaml"
    Then the answer is 200
