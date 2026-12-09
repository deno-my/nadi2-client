# Releasing

This page explains the difference between the builds anyone can make and the official Nadi2 builds.

## Builds anyone can make

Every contributor can build and run every app without secrets:

- iOS: simulator builds need no signing. For your own device, pick your own development team in Xcode and keep that change out of commits.
- macOS, Windows and Linux desktop: `createDistributable` and the `package*` tasks produce unsigned apps and installers.
- Android: debug builds are signed with the default Android debug key that the Android tools create on your machine.
- CLI and web: no signing involved.

The commands are in [development.md](development.md). You never need signing keys, certificates, store accounts or API credentials to contribute, and no pull request should ever add any.

Unsigned builds are for development and testing. Do not publish them as Nadi2 apps; see [TRADEMARKS.md](../TRADEMARKS.md).

## Official builds

Official signed builds and store releases are made only by maintainers, through protected GitHub Actions workflows. Those workflows:

- run only from protected branches or tags, after maintainer approval through a protected GitHub environment
- hold the signing material (Apple certificates and provisioning profiles, the Android upload key, desktop signing and notarization credentials) as encrypted secrets that are never available to pull requests from forks
- build, sign, notarize where required, and upload to the stores or to GitHub Releases

These release workflows are not in the repository yet. They will be added when the first platform is ready to ship, starting with iOS and macOS.

Store listings and store IDs are not decided yet. The application id `com.nadi2.client` is used for development builds.

## Release process (planned)

1. Update `CHANGELOG.md`: move entries from `Unreleased` into a new version section.
2. Bump the version in `shared/core` (`AppInfo.VERSION`) and in the app shells.
3. Open a pull request with those changes and merge it after review.
4. A maintainer tags the merge commit as `vX.Y.Z`.
5. The protected release workflow builds and signs the apps from that tag.
6. A maintainer checks the builds and publishes them.

Versions follow [Semantic Versioning](https://semver.org/).
