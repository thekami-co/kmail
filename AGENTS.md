# Repository rules

- Work only on `main`. Never create branches. You may commit and push to `main`.
- Before work, run `git pull --ff-only`. Never force push or rewrite history.
- After every push, watch GitHub Actions with `gh run watch`. On failure, read `gh run view --log-failed`, fix on `main`, and push again until green.
- Never disable tests or checks. Stop and notify the maintainer if the same error survives three fixes or a secret is needed.
- Every push to `main` runs the automatic Release workflow. Do not create tags or releases outside that workflow unless the maintainer asks. Never commit keystores, secrets, or logs.
- Do not run Gradle locally in Termux (no Android SDK). Build in GitHub Actions.
- For Android work, use `claude-android-ninja` and `compose-expert` when available.
