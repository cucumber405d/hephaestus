# What must stay true whoever edits the settings. The provider is a mock: no network, no token.
mock_provider "github" {}

override_resource {
  target = github_repository.hephaestus
}

run "main_is_protected" {
  command = plan

  assert {
    condition     = github_repository_ruleset.main.enforcement == "active"
    error_message = "The rules of main are switched off"
  }
  assert {
    condition = alltrue([
      github_repository_ruleset.main.rules[0].deletion,
      github_repository_ruleset.main.rules[0].non_fast_forward,
      github_repository_ruleset.main.rules[0].required_linear_history,
    ])
    error_message = "main can be deleted, rewritten or merged into with a merge commit"
  }
  assert {
    condition     = github_repository_ruleset.main.rules[0].pull_request[0].allowed_merge_methods == tolist(["squash"])
    error_message = "One pull request must stay one commit on main"
  }
  assert {
    condition     = length(github_repository_ruleset.main.bypass_actors) == 0
    error_message = "Somebody may bypass the rules of main"
  }
}

run "only_squash_merges" {
  command = plan

  assert {
    condition = (github_repository.hephaestus.allow_squash_merge
      && !github_repository.hephaestus.allow_merge_commit
    && !github_repository.hephaestus.allow_rebase_merge)
    error_message = "One pull request must stay one commit on main"
  }
}

run "workflows_start_with_read_only" {
  command = plan

  assert {
    condition     = github_workflow_repository_permissions.hephaestus.default_workflow_permissions == "read"
    error_message = "A workflow without its own permissions could write"
  }
}
