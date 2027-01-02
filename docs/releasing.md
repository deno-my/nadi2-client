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

### Sign in with Apple, passkeys and the App Store

- iOS: the App ID needs the Sign in with Apple and Associated Domains capabilities (`apps/ios/Nadi2/Nadi2.entitlements`).
- Mac: Sign in with Apple and passkeys work only in an app signed with a provisioning profile that has the capability. Give the profile's path and the signing identity; without a profile the app has neither entitlement:

  ```sh
  ./gradlew :apps:desktop:packageDmg -Pnadi2.macBundleId=com.nadi2.desktop -Pnadi2.macProvisioningProfile=<path> \
    -Pcompose.desktop.mac.sign=true -Pcompose.desktop.mac.signing.identity="<Developer ID name>"
  ```

  The build adds the profile's app and team ids to `apps/desktop/entitlements.plist`, and leaves Sign in with Apple out when the profile does not allow it. Before a release, check that the Mac profile has Associated Domains:

  ```sh
  security cms -D -i <path> | grep -A1 associated-domains
  ```

- Passkeys also need the server's domain to list both apps: `PASSKEY_APPLE_APP_IDS` on the server holds `<team>.com.nadi2.app` and `<team>.com.nadi2.desktop`, and `https://nadi.bot/.well-known/apple-app-site-association` shows them. Development ids (`.dev`) are not listed, so passkeys do not work in those builds. The iOS app turns them on with `NadiPasskeyDomain` in `apps/ios/Nadi2/Info.plist`.

- The paid plans on iPhone are the App Store subscriptions `com.nadi2.app.sub.monthly` and `com.nadi2.app.sub.yearly`. The app shows the price the store gives.

### The programs in Contents/Helpers

The Mac app holds a second program, `Contents/Helpers/nadi2-computer-helper`, built from `shared/computer/helper`. So every `createDistributable` and `package*` on a Mac needs [Rust](https://rustup.rs) 1.95 or later, for the kind of Mac the JDK is for.

Three more are built from `shared/computer/mac` and need Swift, from Xcode or its Command Line Tools: `nadi2-mac-apps` reaches the Mac's own apps for bots, `nadi2-speech` its speech recognition for dictation, and `nadi2-call-sound` records and plays in a call.

The packager signs only the Java runtime and the app. The build then signs each program with the same certificate and the hardened runtime, and signs the app again, as its signature covers them. The computer helper gets no entitlements; the others get those in `apps/desktop/helpers`. macOS asks in the app's name, so the app has the same ones in `entitlements.plist`, and the reasons it shows are `macReasons` in `apps/desktop/build.gradle.kts`, in English and Malay. The English ones are also in each program's `Info.plist`: change both. A build without a certificate does the same with a signature that names nobody. Before a release is notarized, check that all name the same team:

```sh
codesign --verify --strict --deep "Nadi Bot.app"
for program in nadi2-computer-helper nadi2-mac-apps nadi2-speech nadi2-call-sound; do
  codesign -dvv "Nadi Bot.app/Contents/Helpers/$program" 2>&1 | grep -E "Authority|Team|flags"
done
```

macOS gives Screen Recording and Accessibility to the app, by its signature. An app signed by another team, or not at all, asks for them again. The licences of the helper's crates are in `Contents/Resources/computer-helper-notices.txt`, written by the build.

### Mac updates

There are two release lines, each with a feed of its own: Stable is the Mac app before this one, and Beta is this app. This app reads only a Beta feed. It refuses the Stable addresses, a feed that names another line, and an app without `NadiReleaseLine` = `beta` in its Info.plist, as both apps have the same bundle ID.

A release build is given its feed's address, a folder on a web server:

```sh
./gradlew :apps:desktop:packageDmg -Pnadi2.macBundleId=com.nadi2.desktop -Pnadi2.updateFeed=https://<host>/<folder> <signing options as above>
```

A build without it, such as every local, CI and `.dev` build, never looks for updates. The folder holds `beta-mac.json` and the zipped, signed and notarized app for each kind of Mac:

```json
{
  "line": "beta",
  "version": "2.0.1",
  "minimumSystemVersion": "13.0",
  "files": [{ "arch": "arm64", "name": "Nadi-Bot-2.0.1-arm64.zip", "sha512": "<hex>", "size": 92811897 }]
}
```

```sh
ditto -c -k --keepParent "Nadi Bot.app" Nadi-Bot-2.0.1-arm64.zip
shasum -a 512 Nadi-Bot-2.0.1-arm64.zip && stat -f %z Nadi-Bot-2.0.1-arm64.zip
```

Upload the zip first and `beta-mac.json` last. The version has to match `CFBundleShortVersionString`, and only plain versions such as 2.0.1 are offered. The app installs an update only when macOS confirms the running app's own designated requirement for it, so it has to be signed by the same team. `arch` is `arm64` or `x64`.

### iPhone extensions

The iPhone app has three extensions, each with an App ID and a provisioning profile of its own:

| Target | App ID | For |
| --- | --- | --- |
| `Nadi2Notifications` | `com.nadi2.app.notifications` | A bot's picture on a notification |
| `Nadi2Widgets` | `com.nadi2.app.widgets` | Widgets and Live Activities |
| `Nadi2Share` | `com.nadi2.app.expo-sharing-extension` | Sharing to a chat from another app |

The app, `Nadi2Widgets` and `Nadi2Share` share the App Group `group.com.nadi2.app`, so their App IDs need the App Groups capability with that group. These are the identifiers of the app before this one, so an update takes the place of the old extensions. A Debug build uses `com.nadi2.app.dev` in all of them, also in the group.

The names inside them are kept too, so a widget someone placed and the server's pushes still find what they name: the widget kind `HomeBots` with its intent `HomeBotsIntent`, and the Live Activity types `WorkActivityAttributes` and `VoiceMessageAttributes`. The server pushes to the topic `<bundle ID>.push-type.liveactivity`, and changes to `WorkActivityAttributes` need a change on the server.

The app keeps the `audio` background mode for a call, a meeting and a message spoken to Siri: iOS would otherwise stop the recording, and the sending after it, while another app is in front.

### Apple Watch

The iPhone app holds the Watch app, and the Watch app holds its complications. Each has an App ID and a provisioning profile of its own, both with the App Groups capability and the group `group.com.nadi2.app`:

| Target | App ID | For |
| --- | --- | --- |
| `Nadi2Watch` | `com.nadi2.app.watchkitapp` | The Watch app |
| `Nadi2WatchComplications` | `com.nadi2.app.watchkitapp.complications` | Bots on the watch face |

Their version and build number have to be those of the iPhone app. The identifiers are those of the app before this one. So are these names, which watch faces, shortcuts and the Action button save, so do not change them: the widget kind `WatchChatComplication`, the types `ChatComplicationIntent` with its parameter `bot`, `ChatEntity` and `TalkToBotIntent`, the link scheme `nadi2-watch`, and the file `watch-chats.json` in the App Group.

### Notifications

- iOS: the App ID needs the Push Notifications and Communication Notifications capabilities. The extension that adds the bot's picture has an App ID and a provisioning profile of its own, `com.nadi2.app.notifications`. A Debug build registers with Apple's sandbox and a Release build with production; the server has to send with the same one, for the same bundle ID.
- Mac: nothing to set up. macOS lists the app in Notification settings once it has asked.

## Release process (planned)

1. Update `CHANGELOG.md`: move entries from `Unreleased` into a new version section.
2. Bump the version in `shared/core` (`AppInfo.VERSION`) and in the app shells. On iOS, General in Settings shows `MARKETING_VERSION` from the Xcode project; the other apps show `AppInfo.VERSION`.
3. Open a pull request with those changes and merge it after review.
4. A maintainer tags the merge commit as `vX.Y.Z`.
5. The protected release workflow builds and signs the apps from that tag.
6. A maintainer checks the builds and publishes them.

Versions follow [Semantic Versioning](https://semver.org/).
