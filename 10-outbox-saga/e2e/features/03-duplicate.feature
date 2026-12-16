Feature: The order saga — a duplicate message
  Messaging delivers at least once. A participant that sees the same first message again recognises it and does
  nothing twice.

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
