Feature: Failures while consuming — retries, the dead-letter topic, duplicates
  A failing notification is retried with backoff (1 s, 2 s, 4 s); after the last retry the event goes to the
  dead-letter topic and does not block the partition. Messaging delivers at least once: a duplicate is recognised.

  Scenario: Two failed attempts, then the retries succeed
    Given notifications fail 2 times before they succeed
    When frank orders an anvil
    Then frank is notified 1 time within 30 seconds
    And the notification came at least 3 seconds after frank's order

  Scenario: A permanent failure goes to the dead-letter topic and is replayed after the fix
    Given notifications for bob fail every time
    When bob orders an anvil
    And carol orders an anvil
    Then carol is notified 1 time within 30 seconds
    And bob is still not notified after 9 seconds
    When the fault is fixed and the dead letters are replayed
    Then bob is notified 1 time within 30 seconds

  Scenario: The same event twice notifies once
    When dora orders an anvil
    Then dora is notified 1 time within 30 seconds
    When dora's last order is published again
    Then the notification service counts a duplicate within 15 seconds
    And dora is notified 1 time
