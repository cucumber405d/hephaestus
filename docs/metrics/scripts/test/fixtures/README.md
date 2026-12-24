# Fixtures: synthetic answers of the GitHub REST API

Invented by hand, not recorded: `example-org/synthetic-repo` does not exist. The shape follows the documentation of
"List workflow runs for a repository", "Get a workflow run attempt", "List pull requests" and "List commits on a pull
request" (REST API, read 2026-12-24), cut to the fields that `dora.py` reads and a few around them. `{{api}}` and
`{{sha:N}}` are filled in by `test_dora.py`: the address of its local server and the commit of pull request N in the
repository that the test builds.
