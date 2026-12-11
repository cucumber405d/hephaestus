# Released contracts

Frozen copies of the last released contract version. `SchemaCompatibilityIT` (Apicurio, `BACKWARD`) compares the
current Avro sources with this baseline. The proto baseline is kept as a copy only: the `buf breaking` check
(`scripts/check-proto.sh`) and the breaking-change scenarios live in 14-contracts-grpc, where the contract evolves.
Never edit a released version: release a new one next to it and move the checks to it.
