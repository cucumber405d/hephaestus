Feature: An event wakes a function
  An event sent to the Broker is delivered by a Trigger to forge-inspector, which is at zero: the event starts it.

  Scenario: forge-inspector wakes from zero and logs the event
    Given "forge-inspector" is at zero within 300 seconds
    When an event is sent to the broker
    Then "forge-inspector" wakes from zero and logs the event within 180 seconds
