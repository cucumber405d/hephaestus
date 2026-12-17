Feature: Only our signed images run in hephaestus-21
  Kyverno verifies the signature and the attestations of every image by its digest and allows our registry only;
  outside 21 the same rules only audit.

  Scenario: Our signed image is admitted
    Then our signed image is admitted in hephaestus-21

  Scenario Outline: An image that is not ours is denied: <what>
    Then the variant <variant> of Inventory is denied by "supply-21-signed-images-key" with "<text>"

    Examples:
      | what               | variant     | text       |
      | unsigned           | unsigned    | not signed |
      | signed by a stranger | foreign-key | not signed |
      | fixable CRITICAL   | vulnerable  | CRITICAL   |

  Scenario: An image of a foreign registry is denied
    Then the image "docker.io/library/nginx:1.29" is denied by "supply-21-allowed-registries" with "registry not allowed"

  Scenario: A signature belongs to the digest, not to the tag
    When our signed image is tagged in the local registry
    Then by that tag it is admitted, pinned to its digest
    When the tag is moved to the unsigned variant
    Then by that tag it is denied by "supply-21-signed-images-key" with "not signed"

  Scenario: Outside 21 an unsigned image runs and is reported
    When the unsigned variant runs in the namespace supply-audit
    Then a policy report there records audit-supply-images as fail within 120 seconds
