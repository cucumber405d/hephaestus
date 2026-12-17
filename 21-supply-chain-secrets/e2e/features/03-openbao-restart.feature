Feature: OpenBao survives a restart without anyone
  The static seal unseals OpenBao by itself; the secrets in the cluster stay what they were.

  Scenario: OpenBao restarts, unseals itself, the secrets stay
    Given OpenBao is unsealed
    When OpenBao is restarted
    Then it is unsealed again by itself
    And the ExternalSecrets sync again with the same values and the same seal key
