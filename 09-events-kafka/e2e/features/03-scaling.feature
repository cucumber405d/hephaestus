Feature: Scaling consumers — a consumer group and a share group
  In a classic consumer group a partition belongs to one member: with 3 partitions, a fourth and fifth member stay
  idle. In a share group (KIP-932) members share partitions, so all of them get work.

  Scenario: Three instances own one partition each, five leave two idle
    When the notification service runs 3 instances
    Then each of the 3 instances owns one of the 3 partitions
    When the notification service runs 5 instances
    Then 2 instances own no partition

  Scenario: A share group spreads events over more members than partitions
    When the share group runs 5 members, each taking 300 ms per event
    And 30 customers order an anvil each
    Then within 15 seconds the share group handled at least 30 events on at least 4 members
