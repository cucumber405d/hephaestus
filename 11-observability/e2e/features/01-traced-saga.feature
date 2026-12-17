Feature: The saga, traced — happy path and rejections
  The order saga of 10 (choreography and orchestration) with telemetry: every order is one trace in Tempo with the
  spans of the services it went through (Delivery via the OpenTelemetry Java agent).

  Scenario Outline: A confirmed order is one trace through all four services (<style>)
    When alice orders 1 "HAMMER-01" with the <style> saga
    Then the <style> order becomes CONFIRMED within 30 seconds
    And the <style> order is one trace with spans of "delivery inventory ordering payment"

    Examples:
      | style         |
      | choreography  |
      | orchestration |

  Scenario Outline: A rejection at payment is one trace (<style>)
    When bob orders 1 "ANVIL-01" with the <style> saga
    Then the <style> order becomes REJECTED within 30 seconds
    And the <style> order's rejection reason is "credit limit exceeded"
    And the <style> order is one trace with spans of "ordering payment"

    Examples:
      | style         |
      | choreography  |
      | orchestration |

  Scenario Outline: Out of stock: rejected at stock, the payment is refunded (<style>)
    When alice orders 1 "TONGS-01" with the <style> saga
    Then the <style> order becomes REJECTED within 30 seconds
    And the <style> order's history contains "PaymentRefunded" within 30 seconds

    Examples:
      | style         |
      | choreography  |
      | orchestration |

  Scenario Outline: Delivery fails: the stock is released and the payment refunded (<style>)
    Given delivery fails for carol
    When carol orders 1 "HAMMER-01" with the <style> saga
    Then the <style> order becomes REJECTED within 30 seconds
    And the <style> order's history contains "StockReleased" within 30 seconds
    And the <style> order's history contains "PaymentRefunded" within 30 seconds

    Examples:
      | style         |
      | choreography  |
      | orchestration |

  Scenario Outline: The first message sent again is recognised by Payment (<style>)
    When alice orders 1 "HAMMER-01" with the <style> saga
    And the <style> order becomes CONFIRMED within 30 seconds
    And the first message of the <style> order is republished
    Then Payment recognises a duplicate within 15 seconds
    And the <style> order is still CONFIRMED

    Examples:
      | style         |
      | choreography  |
      | orchestration |
