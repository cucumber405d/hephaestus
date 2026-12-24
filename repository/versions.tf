terraform {
  required_version = ">= 1.10"

  required_providers {
    github = {
      source  = "integrations/github"
      version = "6.13.0"
    }
  }
}

# The token comes from GITHUB_TOKEN (see README.md) and never from a file
provider "github" {
  owner = "cucumber405d"
}
