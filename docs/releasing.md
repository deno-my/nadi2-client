# Releasing

This page explains the difference between the builds anyone can make and the official Nadi Bot builds.

## Builds anyone can make

Every contributor can build and run every app without secrets:

- iOS: simulator builds need no signing. For your own device, pick your own development team in Xcode and keep that change out of commits.
- macOS, Windows and Linux desktop: `createDistributable` and the `package*` tasks produce unsigned apps and installers.
- Android: debug builds are signed with the default Android debug key that the Android tools create on your machine.
- CLI and web: no signing involved.

The commands are in [development.md](development.md). You never need signing keys, certificates, store accounts or API credentials to contribute, and no pull request should ever add any.

Unsigned builds are for development and testing. Do not publish them as Nadi Bot apps; see [TRADEMARKS.md](../TRADEMARKS.md).

## Official builds

Official signed builds and store releases are made only by maintainers, through protected GitHub Actions workflows. Those workflows:

- run only from protected branches or tags, after maintainer approval through a protected GitHub environment
- hold the signing material (Apple certificates and provisioning profiles, the Android upload key, desktop signing and notarization credentials) as encrypted secrets that are never available to pull requests from forks
- build, sign, notarize where required, and upload to the stores or to GitHub Releases

These release workflows are not in the repository yet. They will be added when the first platform is ready to ship, starting with iOS and macOS.

The iOS and Android store ID is `com.nadi2.app`. Debug and development builds use `com.nadi2.app.dev`.

The Mac app ships from our website, not a store. It uses `com.nadi2.desktop`, the same ID as the current Nadi Bot Mac app, so it can replace it. Development builds use `com.nadi2.desktop.dev`, so they sit beside the installed app.

The Compose desktop plugin has no separate debug bundle id, so `apps/desktop/build.gradle.kts` defaults to `com.nadi2.desktop.dev`. A release build sets the Gradle property `nadi2.macBundleId`:

```sh
./gradlew :apps:desktop:packageDmg -Pnadi2.macBundleId=com.nadi2.desktop
```

### Sign in with Apple and the App Store

- iOS: the App ID needs the Sign in with Apple capability (`apps/ios/Nadi2/Nadi2.entitlements`).
- Mac: Sign in with Apple works only in an app signed with a provisioning profile that has the capability. Give its path as a Gradle property; without it the app has no such entitlement and the button shows an error:

  ```sh
  ./gradlew :apps:desktop:packageDmg -Pnadi2.macBundleId=com.nadi2.desktop -Pnadi2.macProvisioningProfile=<path>
  ```

- Passkeys work only in an app that Apple ties to the server's domain. Both apps hide them until then. In this order:
  1. Turn on the Associated Domains capability for the App IDs `com.nadi2.app` and `com.nadi2.desktop`, and make the Mac's provisioning profile again.
  2. Set `PASSKEY_APPLE_APP_IDS` on the server to `<team>.com.nadi2.app,<team>.com.nadi2.desktop` beside the ids already in it, and check `https://nadi.bot/.well-known/apple-app-site-association`.
  3. iOS: take the comment marks off the associated domain in `apps/ios/Nadi2/Nadi2.entitlements` and off `NadiPasskeyDomain` in `apps/ios/Nadi2/Info.plist`.
  4. Mac: add `-Pnadi2.macPasskeys=true` to the command above.

- The paid plans on iPhone are the App Store subscriptions `com.nadi2.app.sub.monthly` and `com.nadi2.app.sub.yearly`. The app shows the price the store gives.

## Release process (planned)

1. Update `CHANGELOG.md`: move entries from `Unreleased` into a new version section.
2. Bump the version in `shared/core` (`AppInfo.VERSION`) and in the app shells. On iOS, General in Settings shows `MARKETING_VERSION` from the Xcode project; the other apps show `AppInfo.VERSION`.
3. Open a pull request with those changes and merge it after review.
4. A maintainer tags the merge commit as `vX.Y.Z`.
5. The protected release workflow builds and signs the apps from that tag.
6. A maintainer checks the builds and publishes them.

Versions follow [Semantic Versioning](https://semver.org/).
