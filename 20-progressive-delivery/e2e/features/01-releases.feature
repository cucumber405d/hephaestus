Feature: Releases under load — canary with analysis, abort on errors, blue-green with a preview check
  Inventory is released as a canary that walks 10 -> 30 -> 60 % of the traffic, each step checked against the SLO;
  Ordering is released blue-green behind a preview Job. All of it while orders run at 10 per second.

  Background:
    Given orders run through the gateway at 10 per second

  Scenario: The service answers and nothing is being released
    Then stock, availability and an order answer through the ingress
    And the Rollout inventory is Healthy
    And the Rollout ordering is Healthy
    And the route sends everything to the stable Inventory

  Scenario: A good Inventory release walks the canary steps and becomes stable
    When Inventory is released as v2
    Then the Inventory release becomes stable within 15 minutes through the canary weights "10, 30, 60"
    And the route sends everything to the stable Inventory
    And Inventory answers v2 on 20 of 20 reads
    And the analysis of this Inventory release was successful

  Scenario: A bad Inventory release is aborted by its analysis
    Given Inventory runs v2 as the stable release
    When Inventory is released as v3
    And its canary pods fail 30 % of the requests
    Then the Inventory release is aborted within 420 seconds
    And the route sends everything to the stable Inventory
    And Inventory answers v2 on 20 of 20 reads

  Scenario: An Ordering release passes its preview check and switches the active Service
    When Ordering is released blue-green
    Then the Ordering release is Healthy within 600 seconds
    And the active Ordering Service points to the new pods
    And the preview analysis of Ordering passed
    And an availability request answers through the ingress
