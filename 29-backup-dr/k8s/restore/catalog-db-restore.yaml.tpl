# Template of a restored database, filled in by scripts/lib.sh (recover): @NAME@, @SOURCE@ (whose archive), @STORE@,
# @TARGET_TIME@ (without it the recoveryTarget goes away: recovery up to the end of the archive).
# Always a new cluster beside the old one: the damaged database stays untouched until the restored one is proven.
# It is not archived itself, it lives as long as the drill. A restored database that stays in service needs
# spec.plugins with a serverName of its own: it is a new instance and must not write into the old archive.
apiVersion: postgresql.cnpg.io/v1
kind: Cluster
metadata:
  name: @NAME@
  labels:
    hephaestus.io/drill: restore
spec:
  instances: 1
  # Removed at the end of the drill while the catalog is still connected: do not wait 3 minutes for its connections
  smartShutdownTimeout: 1
  storage:
    size: 1Gi
  # tag::recovery[]
  bootstrap:
    recovery:
      source: origin
      # The operator sets a new password for the owner and puts it into the Secret @NAME@-app
      database: catalog
      owner: catalog
      recoveryTarget:
        targetTime: "@TARGET_TIME@"
  externalClusters:
    - name: origin
      plugin:
        name: barman-cloud.cloudnative-pg.io
        parameters:
          barmanObjectName: @STORE@
          serverName: @SOURCE@
  # end::recovery[]
  resources:
    requests:
      cpu: 100m
      memory: 256Mi
    limits:
      memory: 256Mi
