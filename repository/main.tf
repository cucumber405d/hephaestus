# The settings of the repository itself. It existed long before this file: the first run adopts it with "tofu import"
# (README.md) instead of creating it.
resource "github_repository" "hephaestus" {
  name       = "hephaestus"
  visibility = "public"

  has_issues      = true # the forms in .github/ISSUE_TEMPLATE
  has_wiki        = false
  has_projects    = false
  has_discussions = false

  # One pull request is one commit on main
  allow_squash_merge          = true
  allow_merge_commit          = false
  allow_rebase_merge          = false
  squash_merge_commit_title   = "PR_TITLE"
  squash_merge_commit_message = "PR_BODY"
  delete_branch_on_merge      = true
  allow_update_branch         = true

  # "tofu destroy" must never delete the project; removed from the state by accident, it would only be archived
  archive_on_destroy = true
  lifecycle {
    prevent_destroy = true
    # Written by hand on the page of the repository; not a rule
    ignore_changes = [description, homepage_url, topics, pages, template]
  }
}

resource "github_repository_ruleset" "main" {
  name        = "main"
  repository  = github_repository.hephaestus.name
  target      = "branch"
  enforcement = "active"

  conditions {
    ref_name {
      include = ["~DEFAULT_BRANCH"]
      exclude = []
    }
  }

  # No bypass_actors: the rule holds for the owner too. In an emergency set enforcement to "disabled" and say why in the
  # commit.
  rules {
    deletion                = true
    non_fast_forward        = true
    required_linear_history = true

    pull_request {
      # One author: nobody else could approve. In a team this is the first number to raise.
      required_approving_review_count = 0
      allowed_merge_methods           = ["squash"]
    }

    # No required_status_checks: every workflow has a path filter, and GitHub waits forever for a required check whose
    # workflow was not started. See README.md.
  }
}

# GITHUB_TOKEN of a workflow reads only, unless the workflow asks for more. It may open pull requests: release-please does
# (.github/workflows/contracts-release.yml).
resource "github_workflow_repository_permissions" "hephaestus" {
  repository                       = github_repository.hephaestus.name
  default_workflow_permissions     = "read"
  can_approve_pull_request_reviews = true
}

# The labels the issue forms ask for; GitHub leaves out a label that does not exist, without a word
resource "github_issue_label" "erratum" {
  repository  = github_repository.hephaestus.name
  name        = "erratum"
  color       = "b36b00"
  description = "An error in the textbook"
}
