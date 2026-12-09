# Nadi2 Client

Open-source client apps for [Nadi2](https://nadi2.com), built with Kotlin Multiplatform and Compose Multiplatform.

This is one public monorepo for the Nadi2 apps on iOS, macOS, Android, Windows, Linux, the web and the command line. All of them talk to the Nadi2 backend API. The backend is private and is not part of this repository.

The existing Nadi2 apps keep working as they do today. This project will replace them platform by platform once it is stable.

## Platforms and status

iOS and macOS are the primary targets and get attention first. The other platforms build from the same shared code and follow later.

| Platform | Priority | Module | Status |
| --- | --- | --- | --- |
| iOS (18.5 or newer) | Primary | `apps/ios` (Xcode shell) + `shared/ui` framework | Foundations |
| macOS | Primary | `apps/desktop` | Foundations |
| CLI (macOS, Linux, Windows) | Secondary | `apps/cli` | Early skeleton |
| Android | Later | `apps/android` | Foundations |
| Windows | Later | `apps/desktop` | Foundations (email code sign-in only) |
| Linux | Later | `apps/desktop` | Foundations (email code sign-in only) |
| Web (Wasm) | Later | `apps/web` | Experimental skeleton |

"Foundations" means the app signs in, keeps the session token in the platform's secure storage, and shows the signed-in chat list of every space, kept current over the live event stream. Chats do not open yet, and the menu's other places are placeholders. Browser sign-in returns to the app through `nadi2://`, which Windows and Linux builds do not register yet; they sign in with a code sent by email.

"Early skeleton" means the app builds and shows a single screen. There are no real features yet.

The web client runs on Kotlin/Wasm, which is still experimental. Expect breaking changes and gaps in browser support.

The iOS and Android release application id is `com.nadi2.app`. Debug and development builds use `com.nadi2.app.dev`, so they install next to the release app. The Mac app ships from our website and uses `com.nadi2.desktop`, the same ID as the current Nadi2 Mac app, so it can replace it. Mac development builds use `com.nadi2.desktop.dev`, so they sit beside the installed app. Kotlin packages use the root `com.nadi2.client`.

## Quick start

You need JDK 21. For iOS and macOS work you also need a Mac with Xcode.

```sh
git clone https://github.com/deno-my/nadi2-client.git
cd nadi2-client

# Run the shared tests and the CLI tests
./gradlew :shared:core:jvmTest :shared:api:jvmTest :shared:data:jvmTest :shared:ui:jvmTest :apps:cli:test

# Run the desktop app (macOS, Windows, Linux)
./gradlew :apps:desktop:run

# Run the CLI
./gradlew :apps:cli:run --args="--version"
```

To run the iOS app, open `apps/ios/Nadi2.xcodeproj` in Xcode and run the `Nadi2` scheme on a simulator. The full set of commands for every platform is in [docs/development.md](docs/development.md).

## Documentation

- [Development setup](docs/development.md): tools, and how to build and run each app
- [Architecture](docs/architecture.md): modules and how they depend on each other
- [API](docs/api.md): how the apps talk to the Nadi2 API
- [Releasing](docs/releasing.md): how official builds are made
- [Changelog](CHANGELOG.md)

## Contributing

Contributions are welcome. Read [CONTRIBUTING.md](CONTRIBUTING.md) first. Every commit must be signed off under the [Developer Certificate of Origin](https://developercertificate.org/) (`git commit -s`).

Please follow the [Code of Conduct](CODE_OF_CONDUCT.md). Report security problems privately as described in [SECURITY.md](SECURITY.md), never in a public issue. Project roles and decisions are described in [GOVERNANCE.md](GOVERNANCE.md).

## License

Copyright 2026 Denomy. Licensed under the [Apache License 2.0](LICENSE). See [NOTICE](NOTICE).

The Nadi2 name and logo are not covered by that license. See [TRADEMARKS.md](TRADEMARKS.md).
