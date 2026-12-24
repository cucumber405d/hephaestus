Feature: The search follows the catalog
  The catalog writes to PostgreSQL only. Debezium carries each change to Kafka, the search service into OpenSearch: the
  search is always a moment behind, and never for long.

  Scenario Outline: A new item is found by <how>
    Given the catalog on PostgreSQL
    When a tool named "<name>" is put on offer
    Then the search for "<query>" finds it within 15 seconds

    Examples:
      | how                         | name           | query          |
      | its name                    | Schmiedehammer | Schmiedehammer |
      | the second half of its name | Schmiedehammer | Hammer         |
      | a name with a typo          | Blasebalg      | Blasebalk      |
      | another form of its name    | Amboss         | Ambosse        |

  Scenario: What leaves the catalog leaves the search
    Given the catalog on PostgreSQL
    And a tool named "Stechbeitel" is put on offer
    And the search for "Stechbeitel" finds it within 15 seconds
    When it is taken off the shelf
    Then the search for "Stechbeitel" no longer finds it within 15 seconds

  Scenario: Cards in MongoDB do not reach the search
    Only the table of PostgreSQL is captured. The second item proves that enough time has passed for the first.

    Given the catalog on MongoDB
    And a tool named "Handfeile" is put on offer
    When a tool named "Handfeile" is put on offer in the catalog on PostgreSQL too
    Then the search for "Handfeile" finds only the second one within 15 seconds
