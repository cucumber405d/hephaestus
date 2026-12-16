Feature: The mesh retries on its own
  The gate of 19: with the route in mode "resilient" the waypoint retries failed calls, so Ordering sees few errors
  although Inventory fails often — without Resilience4j.

  Background:
    Given the probes run as gateway, ordering and drill, and one outside the mesh

  Scenario: 100 reservations at 30 % faults
    When the inventory route is resilient
    Then the inventory route retries 2 times
    Given every Inventory v1 pod fails 30 % of requests
    When ordering sends 100 reservations to Inventory
    Then fewer than 10 reservations failed
    And at least 115 attempts reached Inventory
    And the waypoint counted retries
