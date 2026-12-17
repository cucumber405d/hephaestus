Feature: The SLO pages when the error budget burns
  30 % errors on every Inventory pod burn the availability budget fast enough for the page alert; Alertmanager
  sends it to alert-sink, and it resolves once the errors stop.

  Background:
    Given orders run through the gateway at 10 per second

  Scenario: The page alert fires and resolves
    Given no page alert of Inventory is active within 900 seconds
    When every Inventory pod fails 30 % of the requests
    Then alert-sink receives the page alert as firing within 600 seconds
    When the Inventory faults are reset
    Then alert-sink receives the page alert as resolved within 600 seconds
