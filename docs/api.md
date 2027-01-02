# Talking to the Nadi Bot API

The apps in this repository are clients of the Nadi Bot service. The server and its source code are private. This page describes the public interface the apps rely on.

## Endpoints

| What | URL |
| --- | --- |
| Service | <https://nadi.bot> |
| App API (spaces, bots, chats for the graphical apps) | <https://nadi.bot/api/app> |
| OpenAPI description of the App API | <https://nadi.bot/api/app/openapi.json> |
| Sign-in routes | <https://nadi.bot/api/auth> |
| REST API, version 1 | <https://nadi.bot/api/v1> |
| OpenAPI description of the REST API | <https://nadi.bot/api/v1/openapi.json> |
| MCP endpoint (for AI assistants and agents) | <https://nadi.bot/api/mcp> |

The graphical apps use the App API, which acts as the signed-in person. The REST API is for API keys
and the CLI. The MCP endpoint is listed for completeness; the apps do not use it.

The base URL is configurable through `Nadi2Config`, so the apps can point at another server, for example a staging server. The default is always `https://nadi.bot`. `nadi2.com`, the address before it, is for webhooks only: the apps take it for `https://nadi.bot` wherever it is saved, typed or set. The sign-in screen has a **Change** link for the server, the desktop app reads `NADI2_SERVER` or `-Dnadi2.server=...`, the iOS app reads `NADI2_SERVER` from the Xcode scheme, and the CLI takes `--server`. A Nadi Bot server running on your machine is usually `http://127.0.0.1:3100` (`http://10.0.2.2:3100` from the Android emulator). Plain `http://` is accepted only for those local addresses.

## Authentication

The API accepts two kinds of credentials.

**App token (graphical apps).** The apps keep an *app token*, which works only on the App API
(`/api/app`). They send it as `Authorization: Bearer <token>`. There are two ways to get one.

*In the app*, the way people sign in. `AccountApi` calls these App API routes, and each answers
`{ token, expiresAt }`, or `{ verificationRequired: true }` when the email has to be verified first:

| Route | For |
| --- | --- |
| `GET /auth/options` | What the server offers: password, sign-up, reset, Apple, and the Google client to use |
| `POST /auth/sign-in/email`, `/auth/sign-up/email` | An email and a password |
| `POST /auth/sign-in/apple` | Apple's identity token from the system's own sheet (iPhone, Mac) |
| `POST /auth/sign-in/google` | The code from Google's page, with its PKCE verifier |

**This computer (Mac app).** When the person lets bots use their Mac, and also at sign-in while they have not
chosen either way, the app calls `POST /devices/pair` with its app token and `{ name, platform, pairingKey, machineIdHash }`, and gets `{ deviceId, userId, token }`.
That token is the computer's own. It opens a WebSocket at `wss://<server>/api/devices/connect`, on which the
server sends the work, and `DELETE /api/devices/self` gives it back. The token ends with the sign-in it was
made with. The server then closes the line with `{ type: "revoked", reason: "session-ended" }`, or refuses it
with 401 and `x-nadi2-device-revoked: session-ended`, and the app pairs again with the next sign-in. Without
that reason the person removed the computer, and the switch goes off.

Before the person chose, the line is open so that a bot can ask, but nothing runs. A bot's request waits for
their answer to one question, and sends `{ heartbeat: true }` every 30 seconds meanwhile, which does not move
the server's own time limit for that request. Allow lets it through on the same line. Cancel answers
`{ error: "The person did not let bots use this computer." }`, saves off and gives the pairing back with
`DELETE /api/devices/self`. A question closed without an answer, or a request whose time ran out, gets
`{ error: "The person did not answer whether bots may use this computer." }`. What cannot exist yet
(`isRunning`, `stop`, `destroy`, `cancelRunWork`) and what the server asks by itself (`factProbe`,
`browserEgressStatus`, `browserEgress`, `screenCheck`, `screenSession`, `screenWatch`) are answered at once,
as by an app with nothing set up, and ask nothing. They also end the requests that wait which they would end
on a computer in use, with `{ error: "Local computer operation stopped" }`: `cancelRunWork` the commands of
its run, `stop` and `destroy` all of the bot's work. Other runs wait on, and the question stays. A choice of
off is kept: then there is no line.

`pairingKey` is 32 random bytes as hex. The app sends the same one until an answer arrives, so a lost answer
adds no computer, and a new one for each pairing and each sign-in. A pairing is refused with `409` and a `code`:

| `code` | What the app does |
| --- | --- |
| `USER_DEVICE_LIMIT` | Says to remove a computer first |
| `UNVERIFIED_USER_DEVICE_LIMIT` | Says to verify the email first |
| `PAIRING_KEY_TAKEN` | Drops the key and asks once more at once, with a new one |

A `401` means that the app's own sign-in may have ended elsewhere. The app asks for the account, and signs the
person out if that is refused too.

Whatever else goes wrong is tried again after a pause that grows to a minute. Before the person chose, none of
this is shown: the switch stays off. A server that does not describe
`/devices/pair` has no Computers page in Settings.

A server may not have these routes yet. The app reads `GET /openapi.json` and leaves out what the
server cannot do, see `ServerRoute`. The first steps of a new account (the plan, the AI
and the first bot) and the App Store purchase use `/onboarding` and `/billing` routes in the same way.

*Through the system browser*, offered only in development builds. The flow is OAuth's authorization
code flow with PKCE (`S256`), served by the App API's `/auth` routes:

1. The app makes a fresh code verifier (32 secure random bytes, base64url) and a `state`, and
   opens `GET /api/app/auth/authorize?code_challenge=…&code_challenge_method=S256&redirect_uri=…&state=…`
   in the system browser. The person signs in on the Nadi Bot website if needed and confirms the app.
2. The browser returns to the app's return link with `code` and `state`, or with
   `error=access_denied` when the person cancels. The app checks that the link is its own and the
   `state` is the one it sent.
3. `POST /api/app/auth/token` with `{ code, codeVerifier, redirectUri }` returns
   `{ token, tokenType: "Bearer", expiresAt }`. A code works once, for about a minute.

The return links:

| Platform | Return link | How it comes back |
| --- | --- | --- |
| iOS | `nadi2app://auth/callback` | `ASWebAuthenticationSession` hands it back; nothing to register |
| Android | `nadi2app://auth/callback` | The intent filter on `MainActivity` |
| macOS, Windows, Linux | `http://127.0.0.1:<port>/callback` | `LoopbackBrowserAuthLauncher` listens on a free loopback port for one sign-in (RFC 8252) |
| Web (Wasm) | none yet | Sign-in is not offered |

`nadi2app://` is a scheme of its own, so it never opens the older Nadi Bot apps' `nadi2://` links.

The token lapses 30 days after it was last used. Signing out calls `POST /api/app/auth/sign-out`,
which ends the token on the server, and then forgets it on the device, even when the server cannot
be reached (the call waits at most 5 seconds). A `401` from any App API route or stream means the
token was signed out elsewhere or lapsed: the app forgets it and shows sign-in.
`GET /api/app/auth/session` says who a token signs in as.

These routes are in the App API description, so `Nadi2AuthApi` calls the generated client.

**API keys (CLI and scripts).** A signed-in user can create API keys on nadi.bot under **Settings > General > API keys**. A key is sent the same way, as `Authorization: Bearer <key>`, to the REST API. In code, `Nadi2Api.setApiKey(key)` sets the key, and the HTTP client adds the header to every request.

Rules for handling credentials:

- Never commit a key or token to this repository, and never put one in a test. Tests use the Ktor `MockEngine`.
- Never log a key, token or the `Authorization` header.
- Store credentials only in the platform's secure storage. `SecureStore` has one implementation per platform: the Keychain on iOS, an Android Keystore key on Android, and the OS keyring on the desktop (login Keychain on macOS, Credential Manager on Windows, Secret Service on Linux). When the desktop has no keyring, the token is kept in memory only. The web build keeps it in memory only for now.

## Versioning

- The REST API is versioned in the path (`/api/v1`). The App API (`/api/app`) is not; the apps build against the pinned copy of its description, and the server may add routes and fields to it.
- Within either API the server may add new endpoints and new fields. Clients must ignore fields they do not know; the shared JSON settings set `ignoreUnknownKeys = true` for this reason.
- A breaking change to the REST API would come as a new path version such as `/api/v2`, and the apps would move to it deliberately.

## Client builds

Every request sends `x-nadi2-client-build: <kind>/<build>`, for example
`ios-native/20261209120000`, the form the server parses. The kind is `ios-native`, `android-native`,
`desktop-native` (macOS, Windows and Linux) or `web` (the Wasm build), and the build is the UTC time
of the last commit (`BuildInfo.BUILD_ID`, set by Gradle; a release build passes
`-Pnadi2.buildId=YYYYMMDDHHMMSS`). A minimum build can then apply to these apps.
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

A chat shows sent messages by the server's `createdAt`, then by `seq` (`ThreadStore`). An event's
`createdAt` is its own, a little off its message's, so a live message is never put above one with a
lower `seq` until a page has told its time. The device's clock orders nothing the server has.

## Calls

A call that goes turn by turn uses the routes of a chat and of its voice. Before it, `POST /voice/prepare`
tells whether the bot has a voice, and `GET /voice/settings` whether the server writes down what is said.
Then each turn goes to `POST /voice/transcribe` with the `callId`, its words to `POST /thread/send` with the
`clientNonce` `call:<callId>:<id>`, and the answer through `/voice/prepare` and `POST /voice/speak`. `phoneCallsEnabled` of `GET /me` is false on a server that has calls off.

A space follows the account's voice unless it has that setting of its own. `/voice/settings` does not say
which one applies: it answers for the copy that `scope` names, the account's without it, and with
`scope=space` a space that follows the account looks as if it had no voice. So `VoiceApi.settingsInUse` first
asks `GET /space-settings` in the call's space, and reads `scope=space` only when `voice` is in the list. A
`404` there is an older server, where the account's voice applies. After any other failure the call does not
start and says why, as it is not known whose voice it is. Dictating in a chat asks in the same way. Speaking,
transcribing and the ticket of a live call take no scope: there the server uses the one that applies.

## Settings of one Space

A Space can have a voice, models and approvals of its own. The pages in Settings and those of a Space are the same
screens over the same classes, `VoiceApi`, `AppApiModelRoles`, `AppApiApprovals` and `AppApiProviderRepository`, which
name whose settings they mean in `scope`: the account's, or with `ofSpace = true` those of the Space the transport
acts in. A `scope` that is named wins on the server. Left out, `/voice/...` takes the account's, and the models and
approvals routes take the one that applies in the Space.

Some things have only one copy, for the account and every Space, also on a Space's page:

- Connections and their keys. `POST /voice/use` switches between the saved ones, and with a null `provider` to the
  server's own voice, which only the account can use. It neither takes nor removes a key. `POST /voice/disconnect`
  takes a `scope` for its answer alone: it removes the key from the account and from every Space.
  `POST /models/credentials/{credentialId}/remove` does the same for a model provider.
- `/approvals/spending-limit`, `/approvals/payments` and `/approvals/uses`, and rules for one computer.

The models page of a Space asks `GET /approvals/mode` without a `scope`, as the Space can still follow the account's
approvals.

## Live calls

A live call is one WebSocket at `/api/voice/live`, beside the App API. `CallApi` opens it in two steps:

1. `POST /api/app/calls/ticket` with `{ botId, spaceId, callId }` answers a ticket. The app chooses the
   `callId`, 8 to 64 letters, digits, `_` or `-`. A ticket works once and for 60 seconds.
2. `AppApiTransport.openSocket` sends it as `Authorization: Bearer <ticket>` with the upgrade. The app's
   own token and `x-nadi2-space-id` do not go along, and no redirect is followed. A test on the JVM and
   on the iPhone simulator reads that header from a real upgrade (`SignInHeaderTests`).

Coming back after a drop takes a new ticket for the same `callId`, and the return code from the server's
`ready` as the first message. All that was said meanwhile goes before the first `alive` of the new
connection, as the server leaves out sound that comes much faster than speech after it. Tickets and return
codes are never logged, shown or kept.

`GET /voice/settings` says with `realtime` whether the voice in use can hold a live call. The app makes one
only over the person's own OpenAI, Gemini or xAI voice; without the field a call goes turn by turn. The
server puts the words of a live call in the chat, so the app sends none of them.

- A third live call of the same person is refused with status 429 at the upgrade. An iPhone's network
  library does not tell the status, so there the app only knows that no line was given.
- When the server ends a call it sends `closed` with an English sentence and no code. `LineReason` has the
  sentences the app knows; any other is shown as it came.

`POST /calls/follow-up` says more to a bot at work, and `POST /calls/end` leaves the card of a call in the
chat. The pinned description leaves these routes out, so `CallApi` is written by hand.

## REST API v1 client

`Nadi2Api` is a small hand-written client for the REST API (`/api/v1`). It reads `info.version`
from the v1 OpenAPI description, which needs no key and is a cheap way to check that a server is
reachable.
