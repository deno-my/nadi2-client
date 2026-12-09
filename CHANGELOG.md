# Changelog

All notable changes to this project are documented in this file.

The format is based on [Keep a Changelog](https://keepachangelog.com/en/1.1.0/), and this project adheres to [Semantic Versioning](https://semver.org/spec/v2.0.0.html).

## [Unreleased]

### Added

- Sign-in through the system browser (the flow the Nadi2 mobile app uses) and with a code sent by email, and sign-out. The session token is kept in the Keychain on iOS, an Android Keystore key on Android and the OS keyring on the desktop.
- An App API client generated at build time from a pinned copy of the OpenAPI description (`shared/api/openapi/app-api.json`). Every request sends `x-nadi2-client-build`.
- Live updates over the thread and notification event streams, with reconnect and backoff.
- Light and dark themes with the colours, type scale, sizes and radii of the Nadi2 design tokens.
- A signed-in chat list: chats of every space under the space's name, pinned first, bots and groups mixed, with a menu behind the list and Sign out in Settings. Wide windows (Mac, iPad) show the list as a sidebar.
- The server can be changed on the sign-in screen, or with `NADI2_SERVER` on the desktop and iOS, for example to a development server at `http://127.0.0.1:3100`.

### Changed

- The black and white home screen is replaced by the sign-in screen and the chat list.

- Kotlin Multiplatform project skeleton with shared modules `core`, `api`, `data` and `ui`.
- App shells for iOS, macOS, Windows and Linux desktop, the CLI, Android and the web (experimental).
- A black and white home screen shared by all graphical apps.
- Contributor documentation, issue and pull request templates, CI and a DCO check.
