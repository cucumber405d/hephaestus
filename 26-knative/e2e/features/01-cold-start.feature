Feature: Cold and warm start
  A Knative Service at zero pods answers its first request after starting a pod (cold start); the next request is
  served warm. The native image starts much faster than the JVM one.

  Scenario Outline: <service> answers from zero, then warm
    Given "<service>" is at zero within 300 seconds
    Then the first request to "<service>" answers 200 and a second one is faster

    Examples:
      | service        |
      | catalog-jvm    |
      | catalog-native |
