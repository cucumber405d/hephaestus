Feature: Metrics and Grafana
  The saga and the outbox publish metrics; Grafana comes with a dashboard and an alert rule as code.

  Scenario: Saga and outbox metrics reach Prometheus
    Then Prometheus has "sum by (style) (saga_completed_total{outcome=\"rejected\"})" within 90 seconds
    And Prometheus has "saga_duration_seconds_bucket" within 90 seconds
    And Prometheus has "outbox_publications_incomplete" within 90 seconds

  Scenario: Grafana provisions the saga dashboard and the outbox alert
    Then Grafana has the dashboard "hephaestus-saga" and the alert rule "Outbox backlog"
