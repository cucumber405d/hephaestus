Feature: The platform APIs — an App and its database through Crossplane
  A team orders an App (a service with its own PostgreSQL) as one namespaced resource; Crossplane composes the
  Deployment, Service, route and the CNPG cluster, keeps them as declared, and removes them with the App.

  Scenario: The team's App from Git is Ready and answers through the ingress
    Then the platform API "databases.platform.hephaestus.ibikus.de" is established within 600 seconds
    And the platform API "apps.platform.hephaestus.ibikus.de" is established within 600 seconds
    And the App "catalog" is Ready within 900 seconds
    And the catalog answers through the ingress at "crossplane.localtest.me"

  Scenario: An App made here: Ready, scaled by its spec, healed after drift, deleted with all it composed
    Given the App "catalog" is Ready within 900 seconds
    When an App "catalog-e2e" with 1 replica and a small database is created
    Then the App "catalog-e2e" is Ready within 900 seconds
    When the App "catalog-e2e" is scaled to 2 replicas by its spec
    Then the Deployment "catalog-e2e" has 2 available replicas within 300 seconds
    When the Deployment "catalog-e2e" is deleted by hand
    Then the Deployment "catalog-e2e" has 2 available replicas within 300 seconds
    When the App "catalog-e2e" is deleted
    Then its Deployment, pods and database "catalog-e2e" are gone within 300 seconds

  Scenario: Invalid input never reaches a composition
    Then the Database manifest "test/invalid/database-huge.yaml" is rejected with "Unsupported value: \"huge\""
    And the Database manifest "test/invalid/database-medium-16.yaml" is rejected with "a medium database needs postgresVersion 17"
