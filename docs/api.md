# Talking to the Nadi2 API

The apps in this repository are clients of the Nadi2 service. The server and its source code are private. This page describes the public interface the apps rely on.

## Endpoints

| What | URL |
| --- | --- |
| Service | <https://nadi2.com> |
| REST API, version 1 | <https://nadi2.com/api/v1> |
| OpenAPI description of the REST API | <https://nadi2.com/api/v1/openapi.json> |
| MCP endpoint (for AI assistants and agents) | <https://nadi2.com/api/mcp> |

The apps use the REST API. The MCP endpoint is listed for completeness; the apps do not use it.

The base URL is configurable through `Nadi2Config`, so the apps can point at another server, for example a staging server. The default is always `https://nadi2.com`. The CLI takes it as `--server`.

## Authentication

The API accepts two kinds of credentials.

**OAuth.** The graphical apps will sign people in with OAuth in the system browser. The app receives tokens and sends the access token as `Authorization: Bearer <token>`. This flow is planned and not implemented yet.

**API keys.** A signed-in user can create API keys on nadi2.com under **Settings > General > API keys**. A key is sent the same way, as `Authorization: Bearer <key>`. API keys are the simplest option for the CLI and for scripts.

In code, `Nadi2Api.setApiKey(key)` sets the key, and the HTTP client adds the header to every request.

Rules for handling credentials:

- Never commit a key or token to this repository, and never put one in a test. Tests use the Ktor `MockEngine`.
- Never log a key, token or the `Authorization` header.
- Store credentials only in the platform's secure storage (Keychain on iOS and macOS, Android Keystore, and so on). The in-memory settings repository is only for tests and early development.

## Versioning

- The REST API is versioned in the path. These apps target `/api/v1`.
- Within v1 the server may add new endpoints and new fields. Clients must ignore fields they do not know; the shared JSON settings set `ignoreUnknownKeys = true` for this reason.
- A breaking change on the server would come as a new path version such as `/api/v2`, and the apps would move to it deliberately.
- `Nadi2Api.fetchApiVersion()` reads `info.version` from the OpenAPI description. It needs no key and is a cheap way to check that a server is reachable.

## Generated client (planned)

`shared/api` is a small hand-written stub today. The plan is to generate the request and response models and the endpoint functions from the public OpenAPI description at <https://nadi2.com/api/v1/openapi.json>, so the client always matches the server.

The generated code will:

- live in `shared/api` and use Ktor and kotlinx.serialization, so it works on every platform
- be produced by a Gradle task from a pinned copy of the spec, so builds do not depend on the network
- keep the current error mapping into `Nadi2Result` and `Nadi2Error`

Until then, add endpoints to `Nadi2Api` by hand only when a screen needs them, and keep them easy to replace.
