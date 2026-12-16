Feature: The order saga — rejections and compensations
  A step that fails rejects the order; the steps already done are compensated.

  Scenario Outline: Over the credit limit: rejected at payment, nothing to compensate (<style>)
    When bob orders 1 "ANVIL-01" with the <style> saga
    Then the <style> order becomes REJECTED within 30 seconds
    And the <style> order's rejection reason is "credit limit exceeded"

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
