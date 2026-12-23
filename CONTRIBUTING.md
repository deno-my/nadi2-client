# Contributing to Nadi Bot Client

Thanks for your interest in improving the Nadi Bot apps. This guide explains how to set up the project, how changes get merged and what we expect in a pull request.

By taking part you agree to follow the [Code of Conduct](CODE_OF_CONDUCT.md).

## Before you start

- Small fixes (typos, small bugs, docs) can go straight to a pull request.
- For anything bigger, such as a new feature, a new module, a new dependency or a change to the architecture, open an issue first and describe what you want to do and why. Wait for a maintainer to agree on the approach before you write a lot of code. This saves everyone time.
- Security problems must not be reported in public issues. See [SECURITY.md](SECURITY.md).
- The Nadi Bot backend is private and is not part of this repository. Issues about server behavior are welcome, but fixes to the server happen elsewhere.

## Setup

Follow [docs/development.md](docs/development.md). In short:

1. Install JDK 21.
2. On a Mac, install Xcode for the iOS and macOS apps. These are the primary platforms.
3. Install Android Studio or the Android command-line tools if you work on the Android app.
4. Clone the repository and run `./gradlew :shared:core:jvmTest` to check that the build works.

You never need signing keys, store accounts or any secret to build and test the apps. Debug builds are unsigned or use the default debug key. See [docs/releasing.md](docs/releasing.md).

## Branches and pull requests

1. Fork the repository, or create a branch if you have write access. Do not commit directly to `main`.
2. Name the branch after the change, for example `fix/home-screen-padding` or `feat/settings-screen`.
3. Keep each pull request focused on one change. Several small pull requests are easier to review than one large one.
4. Write clear commit messages. We use the [Conventional Commits](https://www.conventionalcommits.org/) style for the first line, for example `feat(ui): add settings screen` or `fix(api): handle empty response`.
5. Sign off every commit (see below).
6. Open the pull request against `main` and fill in the template.
7. CI must pass. A maintainer reviews the change, may ask for updates, and merges it when it is ready.

Please do not force-push a branch after review has started unless a maintainer asks you to. Add new commits instead so reviewers can see what changed.

## Developer Certificate of Origin (DCO)

This project uses the [Developer Certificate of Origin](https://developercertificate.org/) instead of a contributor license agreement. By signing off a commit you state that you wrote the change, or otherwise have the right to submit it under the project's license.

Sign off each commit with the `-s` flag:

```sh
git commit -s -m "fix(ui): center the wordmark"
```

This adds a line like the following to the commit message:

```
Signed-off-by: Your Name <you@example.com>
```

The name and email must match the commit author. A CI check rejects pull requests with commits that are not signed off. If you forgot, you can sign off the commits on your branch with:

```sh
git rebase --signoff main
```

and then update the branch with `git push --force-with-lease`. This is the one case where rewriting a branch under review is expected.

## Code style

- Kotlin follows the [official Kotlin coding conventions](https://kotlinlang.org/docs/coding-conventions.html). The `.editorconfig` file sets indentation and line length; most editors pick it up automatically.
- Put code in the lowest module that can hold it. Shared logic belongs in `shared/`, and the app shells in `apps/` should stay thin. See [docs/architecture.md](docs/architecture.md).
- Use the package root `com.nadi2.client`.
- Keep public APIs small and documented with KDoc.
- Never log or print API keys, tokens or personal data.
- User-facing text should be plain, clear English.

## Tests

- Add or update tests for every change in behavior.
- Shared code is tested in `commonTest` so the same tests run on every platform. Network code is tested with the Ktor `MockEngine`, never against the real server.
- Before opening a pull request, run at least:

```sh
./gradlew :shared:core:jvmTest :shared:api:jvmTest :shared:data:jvmTest :shared:ui:jvmTest :apps:cli:test
```

- If you changed an app shell, build that app too. The commands are in [docs/development.md](docs/development.md).

## Dependencies

All versions live in `gradle/libs.versions.toml`. Discuss new dependencies in an issue first. We prefer well-maintained libraries with a license compatible with Apache 2.0.

## License

By contributing you agree that your contributions are licensed under the [Apache License 2.0](LICENSE).
