Feature: Secrets from OpenBao, TLS from cert-manager
  No secret lives in Git or in a manifest: OpenBao holds them, External Secrets brings them into the cluster, and
  the services use them. The shop's certificate comes from the CA of cert-manager.

  Background:
    Given OpenBao is unsealed

  Scenario: Ordering's client secret works at Keycloak
    Then Ordering's client secret from OpenBao gets a token at Keycloak

  Scenario: A customer logs in and orders
    Then alice logs in with her password from OpenBao and orders

  Scenario: The shop answers over HTTPS
    Then the shop answers over HTTPS with a chain of the cert-manager CA
