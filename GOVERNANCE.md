# Governance

Nadi2 Client is an open-source project owned by Denomy. This document describes who makes decisions and how.

## Roles

**Contributors** are anyone who opens an issue, reviews a pull request, or submits a change. No special permission is needed.

**Maintainers** are people appointed by Denomy who can review and merge pull requests, triage issues and make releases. Maintainers are listed through the `CODEOWNERS` file and the repository's GitHub permissions.

**Denomy** owns the project, the Nadi2 name and the official distribution channels (app stores, signing keys and release infrastructure). Denomy appoints and removes maintainers.

## How decisions are made

- Most decisions happen in issues and pull requests. Anyone can comment.
- A pull request needs approval from at least one maintainer who did not write it, and CI must pass, before it is merged.
- Larger changes, such as a new platform, a new module, a major dependency or a change to the architecture, start as an issue. Maintainers aim for agreement in the issue before work starts.
- When maintainers cannot agree, the maintainers appointed by Denomy make the final call and record the reason in the issue.
- Decisions about the Nadi2 service, the backend API and the Nadi2 brand are made by Denomy.

## Releases

Official builds are made only by maintainers, through protected CI workflows that hold the signing keys and store credentials. Contributors never need those secrets. See [docs/releasing.md](docs/releasing.md).

## Becoming a maintainer

Contributors who make steady, high-quality contributions over time, review other people's work and follow the Code of Conduct may be invited to become maintainers. You can also ask an existing maintainer. Denomy decides on new maintainers based on a recommendation from the current maintainers.

Maintainers who are inactive for a long time may be moved to emeritus status. They can return by asking.

## Changes to this document

Changes to this document are made through a pull request and need approval from a maintainer appointed by Denomy.
