Feature: Scale out under load, back to zero after it
  The autoscaler (KPA) scales on requests in flight — target 10 per pod — and back to zero when idle.

  Scenario: 50 concurrent connections scale catalog-native out
    Given "catalog-native" is at zero within 300 seconds
    When 50 connections load "catalog-native" for 25 seconds from inside the cluster
    Then "catalog-native" scales beyond 1 pod within 40 seconds
    And "catalog-native" is at zero within 300 seconds
