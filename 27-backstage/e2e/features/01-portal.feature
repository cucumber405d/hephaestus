Feature: The developer portal
  Backstage on the platform: a catalog of every subproject, TechDocs from the repository, the golden path as a
  template that opens a pull request (here as a dry run), and the pods of a service in its Kubernetes tab.

  Background:
    Given the portal answers its healthcheck within 450 seconds

  Scenario: The catalog knows every subproject
    Then the catalog lists a Component for every subproject within 400 seconds

  Scenario: TechDocs are built from the repository and served
    Then the TechDocs of "26-knative" are built and served within 5 minutes

  Scenario: The template new-app writes the App, its Component and an impact file
    When the template "new-app" runs as a dry run with the test values
    Then the dry run wrote the App equal to the fixture, its catalog Component and an impact file

  Scenario: The template refuses a name against its schema
    Then the template "new-app" refuses the name "Bad_Name"

  Scenario: The Kubernetes tab sees the pods of a service
    Then the Kubernetes plugin sees at least 1 pod of the Component "02-rest-service" labelled "app.kubernetes.io/name=catalog"
