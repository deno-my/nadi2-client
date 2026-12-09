# Architecture

Nadi2 Client is a Kotlin Multiplatform project. Most of the code is shared between platforms. Each app is a thin shell that starts the shared UI on its platform.

## Modules

```
nadi2-client/
├── shared/
│   ├── core   Models, configuration, app constants, result and error types
│   ├── api    HTTP client for the Nadi2 API (Ktor)
│   ├── data   Repositories that combine api and core for the UI
│   └── ui     Compose Multiplatform screens and theme
├── apps/
│   ├── ios        SwiftUI shell (Xcode project) that hosts the shared UI
│   ├── desktop    Compose Desktop app for macOS, Windows and Linux (JVM)
│   ├── cli        Command-line app `nadi2` (JVM, Clikt)
│   ├── android    Android app shell
│   └── web        Browser app on Kotlin/Wasm (experimental)
└── build-logic/   Gradle convention plugins shared by all modules
```

Platforms are listed in priority order. iOS and macOS are the primary targets.

### shared/core

Pure Kotlin with no platform code. Holds `Nadi2Config` (the server base URL, `https://nadi2.com` by default), `AppInfo` (name and version), and the `Nadi2Result` and `Nadi2Error` types that every layer uses to report expected failures.

### shared/api

The network layer. `Nadi2Api` wraps a Ktor `HttpClient` with JSON content negotiation and sends the API key as a Bearer token. Each platform uses its native engine:

| Platform | Ktor engine |
| --- | --- |
| iOS | Darwin (`NSURLSession`) |
| macOS, Windows, Linux desktop and CLI (JVM) | OkHttp |
| Android | OkHttp |
| Web (Wasm) | Js (browser `fetch`) |

The engine is chosen through an `expect`/`actual` function, and tests pass a Ktor `MockEngine` instead. Today the client is a hand-written stub. It will be generated from the public OpenAPI description; see [api.md](api.md).

### shared/data

Repositories that the UI talks to. They hide where data comes from (network, memory, later local storage). The first one is `SettingsRepository`, with an in-memory implementation.

### shared/ui

Compose Multiplatform code: the `Nadi2Theme` (strict black and white) and the screens, starting with `HomeScreen`. `Nadi2App()` is the single entry composable that every shell calls. For iOS this module also builds the static framework `Nadi2UI`, which exposes `MainViewController()`.

## Dependency direction

Dependencies only point toward `core`:

```
apps/*  ──▶  shared/ui  ──────────────────▶  shared/core
                                                ▲  ▲
             shared/data  ──▶  shared/api  ─────┘  │
                  └────────────────────────────────┘
```

- `core` depends on nothing else in the project.
- `api` depends on `core`.
- `data` depends on `api` and `core`.
- `ui` depends on `core`. It will depend on `data` once screens load real data.
- Apps depend on shared modules. Shared modules never depend on apps.
- The CLI depends on `core` (and later `data`), never on `ui`.

Keep platform code out of `commonMain` where possible. When a platform API is needed, declare an `expect` function in common code and implement it per platform.

## How the platform shells fit

| Shell | How it starts the shared UI |
| --- | --- |
| iOS | Xcode project `apps/ios/Nadi2.xcodeproj`. A build phase runs Gradle to produce `Nadi2UI.framework`, and SwiftUI hosts `MainViewController()` in a `UIViewControllerRepresentable`. |
| macOS, Windows, Linux | `apps/desktop` opens a Compose `Window` that renders `Nadi2App()`. |
| CLI | `apps/cli` has no UI. It reads the same `Nadi2Config` and `AppInfo`. |
| Android | `MainActivity` calls `setContent { Nadi2App() }`. |
| Web | `apps/web` renders `Nadi2App()` into the page with `ComposeViewport`. Experimental. |

## Targets

Shared modules compile for:

- `iosArm64` (devices) and `iosSimulatorArm64` (simulators on Apple silicon)
- `jvm` (desktop and CLI)
- `android`, through the Android Gradle Plugin's Kotlin Multiplatform library plugin
- `wasmJs` (web, experimental)

The Intel iOS simulator target `iosX64` is not included, because Compose Multiplatform no longer publishes artifacts for it.

## Build logic

Module build files stay short because shared configuration lives in `build-logic/` as Gradle convention plugins:

| Plugin | Used by | What it does |
| --- | --- | --- |
| `nadi2.kmp.library` | `shared/*` | Kotlin Multiplatform targets, Android library settings, test dependencies |
| `nadi2.compose` | `shared/ui`, `apps/desktop`, `apps/web` | Compose Multiplatform and the Compose compiler |
| `nadi2.android.app` | `apps/android` | Android application settings |
| `nadi2.kotlin.jvm` | `apps/desktop`, `apps/cli` | Kotlin/JVM settings |
| `nadi2.kotlin.serialization` | `shared/core`, `shared/api` | kotlinx.serialization compiler plugin |
| `nadi2.web.app` | `apps/web` | Kotlin Multiplatform with Compose for the web shell |

All library and plugin versions are in `gradle/libs.versions.toml`.
