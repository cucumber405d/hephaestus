Feature: Three resilience mechanisms against a broken supplier
  Inventory reaches the supplier only through Toxiproxy, with one of three mechanisms: r4j (Resilience4j), sccb
  (Spring Cloud Circuit Breaker) and spring (Spring 7 retries, no breaker). A healthy answer fills a cache that the
  mechanisms fall back to. The scenarios build on each other in this order: the cache is filled first, the breakers
  open in the outage and close again in the recovery.

  Scenario Outline: A healthy supplier answers live (<mechanism>)
    When I ask <mechanism> for the offer "ANVIL-01"
    Then the answer is 200 with source "live"
    When I ask <mechanism> for the offer "NOPE-01"
    Then the answer is 404

    Examples:
      | mechanism |
      | r4j       |
      | sccb      |
      | spring    |

  Scenario Outline: 1500 ms of network latency, read timeout 1 s: answered from the cache (<mechanism>)
    Given the network to the supplier adds 1500 ms of latency
    When I ask <mechanism> for the offer "ANVIL-01"
    Then the answer is 200 with source "cache"

    Examples:
      | mechanism |
      | r4j       |
      | sccb      |
      | spring    |

  Scenario Outline: The supplier is down: the breaker stops calling it (<mechanism>)
    Given the supplier answers 503 to everything
    When I ask <mechanism> for the offer "ANVIL-01" 12 times, each answered from the cache
    Then <bound> <calls> calls reached the supplier
    When I ask <mechanism> for the offer "TONGS-01"
    Then the answer is 503

    # spring has no breaker: 12 requests x 3 attempts all reach the supplier
    Examples:
      | mechanism | bound   | calls |
      | r4j       | at most | 12    |
      | sccb      | at most | 10    |
      | spring    | exactly | 36    |

  Scenario Outline: Connections are reset: answered from the cache (<mechanism>)
    Given the network to the supplier resets every connection
    When I ask <mechanism> for the offer "ANVIL-01"
    Then the answer is 200 with source "cache"

    Examples:
      | mechanism |
      | r4j       |
      | sccb      |
      | spring    |

  Scenario Outline: After the open interval the breakers let calls through again (<mechanism>)
    Given the supplier is healthy again
    When the breakers' open interval of 11 seconds has passed
    And I ask <mechanism> for the offer "ANVIL-01"
    Then the answer is 200 with source "live"

    Examples:
      | mechanism |
      | r4j       |
      | sccb      |
      | spring    |
