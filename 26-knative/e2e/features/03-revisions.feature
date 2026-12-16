Feature: Revisions — a traffic split and a tag route
  Each change of a Knative Service is a revision. Traffic can be split between revisions, and a tag gives one
  revision its own host name.

  Scenario: v2 gets about 20 % and its own tag route
    When the revisions v1 and v2 of "catalog-rev" are applied, v2 with the tag "candidate"
    Then 10 to 30 of 100 requests to "catalog-rev" reach revision "v2"
    And the tag route "candidate-catalog-rev.hephaestus-26.knative.localtest.me" answers only with revision "v2"
