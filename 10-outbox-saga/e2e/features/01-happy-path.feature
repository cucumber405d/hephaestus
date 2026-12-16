Feature: The order saga — happy path
  An order runs through payment, stock and delivery. Ordering runs the saga in two styles: choreography (each
  participant reacts to the previous event) and orchestration (Ordering sends each command and keeps the state).

  Scenario Outline: A paid, available and deliverable order is confirmed (<style>)
    When alice orders 1 "HAMMER-01" with the <style> saga
    Then the <style> order becomes CONFIRMED within 30 seconds

    Examples:
      | style         |
      | choreography  |
      | orchestration |
