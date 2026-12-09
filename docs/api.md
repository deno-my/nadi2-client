# Talking to the Nadi2 API

The apps in this repository are clients of the Nadi2 service. The server and its source code are private. This page describes the public interface the apps rely on.

## Endpoints

| What | URL |
| --- | --- |
| Service | <https://nadi2.com> |
| App API (spaces, bots, chats for the graphical apps) | <https://nadi2.com/api/app> |
| OpenAPI description of the App API | <https://nadi2.com/api/app/openapi.json> |
| Sign-in routes | <https://nadi2.com/api/auth> |
| REST API, version 1 | <https://nadi2.com/api/v1> |
| OpenAPI description of the REST API | <https://nadi2.com/api/v1/openapi.json> |
| MCP endpoint (for AI assistants and agents) | <https://nadi2.com/api/mcp> |

The graphical apps use the App API, which acts as the signed-in person. The REST API is for API keys
and the CLI. The MCP endpoint is listed for completeness; the apps do not use it.

The base URL is configurable through `Nadi2Config`, so the apps can point at another server, for example a staging server. The default is always `https://nadi2.com`. The sign-in screen has a **Change** link for the server, the desktop app reads `NADI2_SERVER` or `-Dnadi2.server=...`, the iOS app reads `NADI2_SERVER` from the Xcode scheme, and the CLI takes `--server`. A Nadi2 server running on your machine is usually `http://127.0.0.1:3100` (`http://10.0.2.2:3100` from the Android emulator). Plain `http://` is accepted only for those local addresses.

## Authentication

The API accepts two kinds of credentials.

**Session token (graphical apps).** The apps sign in and keep the session token the server returns.
They send it as `Authorization: Bearer <token>`. Two ways to sign in are implemented:

- **Browser sign-in.** The same flow the Nadi2 mobile app uses to get a token for a native app:
  1. `POST /api/auth/sign-in/social` with `{"provider", "callbackURL": "nadi2://sign-in", "errorCallbackURL", "disableRedirect": true}`, the header `Origin: nadi2://` and `x-skip-oauth-proxy: true`. The answer holds the provider's sign-in URL; a `Set-Cookie` holds the OAuth state.
  2. The app opens `/api/auth/expo-authorization-proxy?authorizationURL=...&oauthState=...` in the system browser: `ASWebAuthenticationSession` on iOS, the default browser elsewhere.
  3. After sign-in the server sends the browser to `nadi2://sign-in?cookie=...`. The session token is the `better-auth.session_token` value in that cookie string.

  The providers to offer come from `GET /api/auth/capabilities` (`providers`, or `sso` on older servers, which signs in with provider `oidc`). On Android and the packaged macOS app, `nadi2://sign-in` comes back through the registered URL scheme. `./gradlew :apps:desktop:run`, Windows and Linux do not register the scheme yet, so they offer only the email code.
- **Email code.** `POST /api/auth/email-otp/send-verification-otp` and then `POST /api/auth/sign-in/email-otp`. The token comes in the `set-auth-token` response header. This needs no browser, so it works on every platform.

Signing out calls `POST /api/auth/sign-out` with the token and then forgets the token on the device, even when the server cannot be reached.

The sign-in routes are not part of the App API description, so `Nadi2AuthApi` is written by hand.

**API keys (CLI and scripts).** A signed-in user can create API keys on nadi2.com under **Settings > General > API keys**. A key is sent the same way, as `Authorization: Bearer <key>`, to the REST API. In code, `Nadi2Api.setApiKey(key)` sets the key, and the HTTP client adds the header to every request.

Rules for handling credentials:

- Never commit a key or token to this repository, and never put one in a test. Tests use the Ktor `MockEngine`.
- Never log a key, token or the `Authorization` header.
- Store credentials only in the platform's secure storage. `SecureStore` has one implementation per platform: the Keychain on iOS, an Android Keystore key on Android, and the OS keyring on the desktop (login Keychain on macOS, Credential Manager on Windows, Secret Service on Linux). When the desktop has no keyring, the token is kept in memory only. The web build keeps it in memory only for now.

## Versioning

- The REST API is versioned in the path (`/api/v1`). The App API (`/api/app`) is not; the apps build against the pinned copy of its description, and the server may add routes and fields to it.
- Within either API the server may add new endpoints and new fields. Clients must ignore fields they do not know; the shared JSON settings set `ignoreUnknownKeys = true` for this reason.
- A breaking change to the REST API would come as a new path version such as `/api/v2`, and the apps would move to it deliberately.

## Client builds

Every request sends `x-nadi2-client-build: <platform>/<version>+<build>`, for example
`ios/0.1.0+20261209120000`. The platform is `ios`, `android`, `macos`, `windows`, `linux` or `web`,
the version is `AppInfo.VERSION`, and the build is the UTC time of the last commit
(`BuildInfo.BUILD_ID`, set by Gradle; a release build passes `-Pnadi2.buildId=YYYYMMDDHHMMSS`).
The server logs the header and refuses no build today.

## Generated App API client

`shared/api` generates the App API client at build time from the pinned description in
`shared/api/openapi/app-api.json`. The `generateAppApi` Gradle task (code in `build-logic`) writes
models and one `Nadi2AppApi` function per route into `shared/api/build/generated/appApi`. The
generated code is never edited or committed. How to refresh the description is in
[shared/api/openapi/README.md](../shared/api/openapi/README.md).

What the generator does with the description:

- Each route's answer becomes a data class named after its operation, such as `SpacesListResponse`, with nested classes for nested objects.
- `enum` values stay `String`, so a value the server adds later never fails to decode. Unions of several object shapes, such as message blocks, stay `JsonElement` for now.
- Requests go through `AppApiTransport`, which adds the base URL, the bearer token, `x-nadi2-client-build` and, when given, `x-nadi2-space-id`. Failures come back as `Nadi2Result.Failure` with a `Nadi2Error`; the server's error `code` and `message` are kept.

## Live updates

`GET /api/app/thread/events` and `GET /api/app/notifications/events` stream Server-Sent Events.
Each `message` event carries one JSON event, a `done` event ends the stream, and an `error` event
reports a failure. The server sends a `heartbeat` event every 20 seconds.

The generated functions open one connection. `LiveUpdates.kt` keeps it open:
`threadUpdates(cursor, botId | groupId)` and `notificationUpdates()` reconnect with exponential
backoff and jitter (1 s doubling to 30 s), reset the wait after a good connection, treat 45 seconds
without data as a dropped connection, drop heartbeats, and stop on 401 or 403. Thread updates resume
after the last `seq` seen. Each connection reports `LiveUpdate.Connected`; after a reconnect, read
once with the plain routes to catch up.

## REST API v1 client

`Nadi2Api` is a small hand-written client for the REST API (`/api/v1`). It reads `info.version`
from the v1 OpenAPI description, which needs no key and is a cheap way to check that a server is
reachable.
