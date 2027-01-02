# Development

This page explains how to set up your machine and build each app. iOS and macOS are the primary platforms, so the Mac and Xcode path comes first.

All commands run from the repository root unless a step says otherwise. Use the Gradle wrapper (`./gradlew`, or `gradlew.bat` on Windows). You do not need to install Gradle.

## Tools

| Tool | Version | Needed for |
| --- | --- | --- |
| JDK | 21 (Temurin recommended) | Everything |
| Xcode | 27 or newer, with the iOS simulator runtime | iOS (macOS only) |
| Android SDK | Platform 37.2 and build tools 36 or newer | Android, and any full `./gradlew build` |
| [Rust](https://rustup.rs) | 1.95 or newer, with `rustfmt` and `clippy` | Packaging the Mac app, which holds the program in `shared/computer/helper`. The three in `shared/computer/mac` need Swift, which comes with Xcode |
| Android Studio or IntelliJ IDEA | Current stable | Optional, for editing Kotlin |

Gradle, Kotlin, the Kotlin/Native toolchain and Node.js for the web build are downloaded automatically on first use. The first build takes several minutes.

### Point Gradle at the Android SDK

Gradle needs to know where the Android SDK is, even if you only work on iOS or macOS, because the shared modules also build for Android. Either set the `ANDROID_HOME` environment variable, or create a `local.properties` file in the repository root:

```properties
sdk.dir=/path/to/your/Android/sdk
```

`local.properties` is ignored by git. Never commit it.

### JDK vendor on macOS

Use a JDK such as Temurin or Corretto. The Compose desktop packaging tasks (`createDistributable`, `packageDmg` and similar) refuse to run on the Homebrew build of OpenJDK. If you use Homebrew's JDK anyway, add `-Pcompose.desktop.packaging.checkJdkVendor=false` to those commands, at your own risk. Do not commit that setting.

## iOS (primary)

The iOS app is a thin SwiftUI shell in `apps/ios/Nadi2.xcodeproj`. It hosts the shared Compose UI from the Kotlin framework `Nadi2UI`, which `shared/ui` builds.

### In Xcode

1. Open `apps/ios/Nadi2.xcodeproj`.
2. Choose the `Nadi2` scheme and an iPhone simulator.
3. Press Run.

The first build step, "Compile Kotlin Framework", runs `./gradlew :shared:ui:embedAndSignAppleFrameworkForXcode` from the repository root. Xcode does not read your shell profile, so if that step cannot find Java, check that `/usr/libexec/java_home -v 21` prints a path.

The app needs iOS 18.5 or newer (`IPHONEOS_DEPLOYMENT_TARGET = 18.5`). Debug builds use the bundle id `com.nadi2.app.dev` and release builds use `com.nadi2.app`.

The project has no development team set. The simulator does not need one. To run on a physical device, choose your own team under Signing & Capabilities in Xcode, and do not commit that change.

### From the command line

Build only the Kotlin framework for the simulator:

```sh
./gradlew :shared:ui:linkDebugFrameworkIosSimulatorArm64
```

Build the whole app for the simulator, signed to run locally (no team needed):

```sh
cd apps/ios
xcodebuild -project Nadi2.xcodeproj -scheme Nadi2 -configuration Debug \
  -destination 'generic/platform=iOS Simulator' \
  -derivedDataPath build/DerivedData CODE_SIGN_IDENTITY=- build
```

Do not add `-sdk`: it would count for the Watch app inside too, which needs its own. Xcode also needs the watchOS platform, see [Apple Watch](#apple-watch).

Keep the signing. A build made with `CODE_SIGNING_ALLOWED=NO` has no entitlements, so the simulator Keychain refuses to store the sign-in and the app shows "Could not save your sign-in on this device". CI builds that way because it only checks that the app compiles.

Install and start it on a simulator that is already running (open the Simulator app first):

```sh
xcrun simctl install booted build/DerivedData/Build/Products/Debug-iphonesimulator/"Nadi Bot.app"
xcrun simctl launch booted com.nadi2.app.dev
```

Only Apple silicon simulators are supported. The Intel simulator target is not built because Compose Multiplatform no longer supports it.

### Project file

The Xcode project is a small hand-written `project.pbxproj`. If you change settings in Xcode, check the diff before committing and leave out personal settings such as your team ID. Files under `xcuserdata/` are ignored.

Besides the app it has three extensions: `Nadi2Notifications`, `Nadi2Widgets` (widgets and Live Activities) and `Nadi2Share` (the share sheet). `Shared/AppGroup.swift` is compiled into the app and the last two: the folder they share, and the types of the Live Activities. The extensions have no strings or pictures of their own; they use the app's, in the language chosen in the app. `NADI_APP_GROUP` in the build settings names its App Group, one for Debug and one for Release. The identifiers are in [releasing.md](releasing.md).

### Apple Watch

`Nadi2Watch` is the Watch app, inside the iPhone app, and `Nadi2WatchComplications` its bots on the watch face, inside the Watch app. They need watchOS 10. The Watch has no sign-in of its own: it asks the iPhone over WatchConnectivity, and the iPhone answers with the app's session.

- `Shared/WatchExchange.swift` and `data/watch/WatchExchange.kt` are the same messages in Swift and Kotlin. Both are tested with the samples in `shared/data/src/jvmTest/resources/watch`, some of which the Watch app before this one wrote. New fields are optional, because the two apps are not always updated together.
- `WatchRelay` answers the Watch. It decides which questions can be answered there. Every other request says to open the iPhone. All permissions are among them, as the server does not say which act in a connected app or cost money. Of a permission only its title is sent, to say what the iPhone is needed for. Of a request for a secret, a password, a code or a login, and of anything else, no word is. The list has no last message for the same reason: it can be a permission. `WatchLink.swift` hands it the messages.
- `WatchHome` and `WatchTalk` hold what the Watch shows. They and `WatchNote` need no Watch, so they are tested on a Mac: `cd apps/ios && swift test`.
- `WatchTries` sends what the person said or answered again by itself for about 30 seconds, with short pauses and at once when the iPhone can be reached. Only what may pass is tried again, such as an iPhone that does not answer, and never a refusal. Every try of a message has the same number (`clientNonce`), which the server takes once in a chat. While the wrist is down nothing is given up, and the time starts anew when the person looks again.
- Both apps write what went wrong to the system's log, with the try, whether the other device could be reached and the time it took, and no word, name or id of a chat. Connect the iPhone, open Console on the Mac, choose the iPhone or the Watch, and search for the subsystem `com.nadi2.watch`. For simulators: `xcrun simctl spawn <device> log stream --predicate 'subsystem == "com.nadi2.watch"'`.

Xcode needs the watchOS platform: `xcodebuild -downloadPlatform watchOS`. Build the Watch app alone, and look at a screen with made-up chats and no iPhone. `WATCH_DEMO` is one of the scenes in `WatchDemo.swift`, which only a Debug build has, `WATCH_DEMO_TEXT=1` makes the text large, as the simulator has no setting for it, and the drawing test saves the bots' pictures:

```sh
./gradlew :shared:ui:jvmTest --tests '*WatchDrawingsTest'
cd apps/ios
xcodebuild -project Nadi2.xcodeproj -target Nadi2Watch -configuration Debug -sdk watchsimulator \
  ARCHS=arm64 SYMROOT=$PWD/build/watch OBJROOT=$PWD/build/watch/obj CODE_SIGN_IDENTITY=- build
xcrun simctl install <watch> build/watch/Debug-watchsimulator/Nadi2Watch.app
SIMCTL_CHILD_WATCH_DEMO=question SIMCTL_CHILD_WATCH_DEMO_PICTURES=$PWD/../../shared/ui/build/watch \
  xcrun simctl launch <watch> com.nadi2.app.dev.watchkitapp -AppleLanguages '(ms)'
```

## macOS desktop (primary)

The desktop app in `apps/desktop` is a Compose Desktop app on the JVM. The same code runs on macOS, Windows and Linux.

Run it:

```sh
./gradlew :apps:desktop:run
```

To look at the app without a server or an account, run the demo. It opens the real desktop app, signed in to an in-memory fake server with the same made-up bots and group as the screenshots. Nothing goes over the network. The demo and the fake server live in `apps/desktop/src/test`, so no build of the app contains them.

```sh
./gradlew :apps:desktop:runDemo
```

The demo can start in other places: `NADI2_DEMO_START=new` is signed out, and whoever signs in has a new account with its first steps; `signin` is signed out of the usual account. `NADI2_DEMO_UNVERIFIED=true` shows the email banner, `NADI2_DEMO_ZONE=America/New_York` the time zone question, `NADI2_DEMO_PLAN=paid` (or another `plan` of the demo server, below) gives it credit and a plan, `NADI2_DEMO_SPACE=<id>` has that space as the one shown last (any made-up id is one the person has left), `NADI2_DEMO_THEME=light` or `dark` sets the theme and `NADI2_DEMO_LANGUAGE=en` or `ms` the language. Any email works, and any password but `wrong`.

For the iPhone app, serve the same made-up data on this computer and start the simulator's app against it:

```sh
./gradlew :apps:desktop:runDemoServer
SIMCTL_CHILD_NADI2_SERVER=http://127.0.0.1:3199 xcrun simctl launch booted com.nadi2.app.dev
```

`curl -X POST '127.0.0.1:3199/demo?account=new'` changes what it serves: `account=new` or `usual`, and `verified`, `paid`, `verifyFirst`, `firstBotFails` (`true` or `false`) and `zone`. `plan=paid`, `sources` (an allowance and credit of every kind), `trial`, `free`, `ended` or `member` gives it credit and a plan in that state, `thread=long` fills every chat past the screen and `thread=cards` ends it with a long question and a permission (`NADI2_DEMO_THREAD=cards` on a computer; `rich` in either has a table, pictures, a chart and other wide things, and `command`, `apikey`, `login-card`, `code`, `payment-card` or `contact` a request for that; `answers=fail` refuses what is sent, until `answers=take`). `peers=none` leaves what two bots said to each other empty, `peers=fail` refuses it, `peers=slow` takes a minute, `peers=long` makes it several pages, of which `peers=older-fail` refuses and `peers=older-slow` delays all but the newest, and `peers=usual` brings it back. `ask=Hello&bot=<id>` has a bot answer in its open chat, `routine=<name>` with it makes that a routine's run, and `pace=2500` has each thing the bot does first take that many milliseconds (`NADI2_DEMO_PACE` in the demo on a computer). `writes=between` has it write the start of its reply between two tools, until `writes=last` (`NADI2_DEMO_WRITES=between` on a computer). `alert=help&bot=<id>&space=<id>&title=Writer&body=Hi` sends the open apps a bot's news. `NADI2_DEMO_PORT` changes the port.

The simulator has no push of its own from a server, but takes one from a file, as the server would send it:

```sh
echo '{"aps":{"alert":{"title":"Writer","body":"The note is ready."},"badge":5},"body":{"kind":"completion","botId":"bot-writer-13","spaceId":"personal","threadId":"t"}}' > news.apns
xcrun simctl push booted com.nadi2.app.dev news.apns
```

It does not run the notification extension, so the bot's picture shows only on a device.

Widgets, the share sheet and the live card of the bots at work need the App Group, so they work only in a build with its entitlements. `curl -X POST '127.0.0.1:3199/demo?phone=pictures'` serves one bot in each state, `phone=busy` puts another one to work and `phone=usual` brings the demo's own bots back. `device=calendars` and then `device=event`, `events` (a month), `day` (one day of events), `reminder` or `reminders` has the bot of the open chat ask that of the simulator's Calendar and Reminders. Only a device can show a Live Activity pushed by a server, or record a message for Siri while it is locked.

`NADI2_DEMO_UPDATES=<address>` lets a packaged copy of the demo update itself from a feed on this computer (see [releasing.md](releasing.md#mac-updates) for its form).

To try a link, use a test build's scheme: `xcrun simctl openurl booted 'nadi2dev://thread?botId=<bot>&spaceId=<space>'` in the simulator, or `open 'nadi2dev://app/<bot>'` for a packaged Mac app. `AppLink` lists the places a link can name.

`NADI2_DEMO_STEPS=<file>` makes the demo follow the lines added to that file, such as `click 200 500`, `swipe 600 300 80` (two fingers on a trackpad), `type aina@example.com`, `key 27` or `shot <file>`, to take screenshots of the real window without touching the mouse (`DemoSteps.kt`). In a packaged copy, `menus`, `choose File > New…` and `press k 40 meta` read and work the native menus and press keys as macOS does. `NADI2_DEMO_LINK=nadi2://page?pageId=page-penang` opens that page at start, and the demo prints what a page has the app ask for. `NADI2_DEMO_PAGE=slow`, `missing` or `framed` changes how the demo's saved page is served (`Showcase.kt`). `NADI2_DEMO_VIDEO=<file>` puts that video in the demo's chat in place of its own, to try it in the player. The demo's Ops chat holds the transcript cases the current Nadi Bot app handles: a routine's hidden prompt, reactions, answered permissions of each kind and one still waiting; `renderScreenshots` draws it as the `parity-*` shots.

Render the screens and the design-system components offscreen to `apps/desktop/build/screenshots/` with the same data (no window needed). Each shot is drawn at the design mockups' sizes, an iPhone (390 by 844 points) and a Mac window (1280 by 800), in light and dark, at 2x:

```sh
./gradlew :apps:desktop:renderScreenshots
```

`-Pnadi2.only=chatlist-mac` renders only the shots whose file name starts with that text. `-Pnadi2.mockups=<folder>` compares with a folder of mockup PNGs named the same way (`chatlist-iphone-light.png`): each comparison, mockup on the left and render on the right, goes to `compare/`. The chat, composer and new-bot shots are built from the components until those screens exist; `components-*.png` shows every component on one sheet. See [design-system.md](design-system.md).

Build a standalone `Nadi Bot.app` without an installer:

```sh
./gradlew :apps:desktop:createDistributable
open "apps/desktop/build/compose/binaries/main/app/Nadi Bot.app"
```

Build a `.dmg` installer:

```sh
./gradlew :apps:desktop:packageDmg
```

These builds use the bundle id `com.nadi2.desktop.dev`, so they sit beside an installed Nadi Bot Mac app. The released Mac app uses `com.nadi2.desktop`, which a maintainer sets for release builds with `-Pnadi2.macBundleId=com.nadi2.desktop` (see [releasing.md](releasing.md)). Do not commit that setting.

These builds are not signed or notarized, so macOS may warn when you open them. Official signed builds are described in [releasing.md](releasing.md).

### Trying a call

Calls are hidden in every release (`CALLS` in `shared/ui`, `ui/calls/CallsShown.kt`). A development build has them: a chat with one bot shows the call button in the empty message box, when the server has the call routes.

- Mac: build the app with `createDistributable` and open it from `apps/desktop/build/compose/binaries/main/app`. From Gradle there is no button, as the sound of a call is in a helper of the packaged app.
- iPhone: run a Debug build from Xcode on a phone.

A call is live when an OpenAI, Gemini or xAI voice of your own is chosen in Settings, Voice. With the free voice, "Nadi Bot - Free", it goes turn by turn. The tests make up the server's end of a live call (`FakeLines` in `shared/ui`), so none of them needs an account.

### Trying the sound of a call

A development build also has a sound check, which records and plays through the sound of a call alone, with no server and no account. It plays a test voice, and you can hear what the microphone heard, which shows whether echo cancelling works. It also shows when a call that goes turn by turn would think that you began and finished speaking. The numbers for that are in `SpeechNumbers` (`shared/data`, `calls/EndOfSpeech.kt`). What it hears stays in memory.

- Mac: build the app with `createDistributable`, quit it if it is open, and start it with `open "apps/desktop/build/compose/binaries/main/app/Nadi Bot.app" --args sound-check`. From Gradle there is no sound, as macOS would ask for the microphone in the name of the terminal.
- iPhone: run a Debug build from Xcode and open the link `nadi2dev://sound-check`, for example by typing it in Safari's address field.

The Mac's is in `apps/desktop/src/devTools`, which `devTools` in `build.gradle.kts` adds only to development builds. The iPhone's is in `Calls/SoundCheck.swift`, between `#if DEBUG` and `#endif`. `DevToolsTest` checks both.

## CLI

The `nadi2` command-line app lives in `apps/cli` and runs on any JVM.

```sh
./gradlew :apps:cli:run --args="--version"
./gradlew :apps:cli:run --args="--server https://nadi.bot"
./gradlew :apps:cli:run --args="--help"
```

Install a local launcher script and run it directly:

```sh
./gradlew :apps:cli:installDist
apps/cli/build/install/nadi2/bin/nadi2 --version
```

## Android

The Android app in `apps/android` uses application id `com.nadi2.app` (`com.nadi2.app.dev` for debug builds), minimum SDK 26 and target SDK 37.

Build a debug APK:

```sh
./gradlew :apps:android:assembleDebug
```

The APK is written to `apps/android/build/outputs/apk/debug/`. Install it on a running emulator or a connected device with:

```sh
./gradlew :apps:android:installDebug
```

You can also open the repository in Android Studio and run the `apps.android` configuration.

## Windows and Linux desktop

Use the same desktop commands as for macOS:

```sh
./gradlew :apps:desktop:run
./gradlew :apps:desktop:createDistributable
```

Installers can only be built on their own operating system:

```sh
./gradlew :apps:desktop:packageMsi   # on Windows
./gradlew :apps:desktop:packageDeb   # on Linux
```

## Web (experimental)

The web app in `apps/web` runs on Kotlin/Wasm in browsers with WebAssembly garbage collection support (current Chrome, Firefox and Safari). It is experimental.

Start a development server, which opens the app in your browser:

```sh
./gradlew :apps:web:wasmJsBrowserDevelopmentRun
```

Build a static production bundle into `apps/web/build/dist/wasmJs/productionExecutable/`:

```sh
./gradlew :apps:web:wasmJsBrowserDistribution
```

## Running against a local Nadi Bot server

Every app starts on `https://nadi.bot`. To use a Nadi Bot server on your machine instead (usually `http://127.0.0.1:3100`):

- In a development build of any app, choose **Change** next to the server on the sign-in screen, then **This computer**. From the Android emulator, type `http://10.0.2.2:3100`.
- Desktop: `NADI2_SERVER=http://127.0.0.1:3100 ./gradlew :apps:desktop:run`. **Continue in browser** opens the system browser, or runs the command in `BROWSER` with the address when that is set.
- iOS: set the environment variable `NADI2_SERVER` in the `Nadi2` scheme (Product > Scheme > Edit Scheme > Run > Arguments). Do not commit that change.

The server must have the App API switched on (`NADI2_APP_API_ENABLED=true`). **Continue in browser** and **Change** show only in development builds: `./gradlew :apps:desktop:run`, the Debug configuration on iOS and debug builds on Android. A packaged or release app signs in with Apple, Google or an email and password, so its server needs the routes in [api.md](api.md#authentication). For the browser sign-in the desktop listens on a loopback port for the browser's return. On iOS and Android the browser returns to `nadi2app://auth/callback`.

## Tests

Shared code is tested in `commonTest`. The quickest check runs those tests on the JVM, plus the CLI tests:

```sh
./gradlew :shared:core:jvmTest :shared:api:jvmTest :shared:data:jvmTest :shared:ui:jvmTest :apps:cli:test
```

What bots can do on a Mac is tested on one, with real commands in a temporary folder and the helper's made-up desktop. No screen, mouse or keyboard is touched. The Mac's own apps are made up too: `buildMacAppsDemo` builds a program that knows only the tests' Messages and sends nothing, and the scripts for Notes and Mail run on apps made of JavaScript. Never try the real program on your own data in a test. `buildCallSoundDemo` builds the sound of a call with a made-up microphone that hears what is played, so macOS asks nothing. Without `NADI2_HELPER_DEMO`, `NADI2_MAC_APPS_DEMO` and `NADI2_CALL_SOUND_DEMO` the tests that need them are skipped:

```sh
(cd shared/computer/helper && cargo test --features demo)
./gradlew :shared:computer:buildMacAppsDemo :shared:computer:buildCallSoundDemo
NADI2_HELPER_DEMO=$PWD/shared/computer/helper/target/debug/nadi2-computer-helper \
  NADI2_MAC_APPS_DEMO=$PWD/shared/computer/build/mac-demo/nadi2-mac-apps \
  NADI2_CALL_SOUND_DEMO=$PWD/shared/computer/build/mac-demo/nadi2-call-sound ./gradlew :shared:computer:test
```

`RealServerTest` runs the same code against a real server on this computer: pairing, bots' commands and files, a restart, removal and signing out. It is skipped unless both of these are set, takes only addresses at `127.0.0.1`, and makes its own test accounts, so give it a scratch database:

```sh
NADI2_TEST_SERVER=http://127.0.0.1:3390 NADI2_TEST_SERVER_CONTROL=http://127.0.0.1:3391 ./gradlew :shared:computer:test --tests '*RealServerTest'
```

The control address is a small program of your own beside the server. It takes `POST` with JSON: `/start`, `/stop` and `/crash` (which answer once that is done), `/verify {email}` (answers the account's `id`), `/list {userId}` and `/rows {userId}` (its computers as the server lists them, and all it ever had with `revokedBy`), `/run {userId, request}` (sends a request to the computer as a bot's work is sent, and answers `values` and `error`), and `/runOwn`, the same with only the server's own time limit, which also answers `millis`. The server needs `NADI2_APP_API_ENABLED=true`. `howLongTheServerWaits` measures that limit for a request that waits for the person; it takes over ten minutes and runs only with `NADI2_TEST_SERVER_WAIT` set.

`RealNeedsYouTest` does the same for "Needs you": it answers a question, an approval, a secret and a takeover, and a second signed-in client must see each one go. It also checks the chat list with two Spaces and a pinned bot. Set the same two addresses and run `./gradlew :shared:ui:jvmTest --tests '*RealNeedsYouTest'`. With `NADI2_TEST_SHOTS=<folder>` it also saves pictures. Its control address takes `/signup {name, email, password}` (answers `userId` and `spaceId`), `/token {email, password}` (answers an app `token`), `/space {userId, spaceId, name}` (another Space beside that one, answers `spaceId`), `/bot {userId, spaceId, name, color, pinned}` (answers `botId` and `threadId`) and `/run {userId, spaceId, botId, threadId, status, messages, agoMinutes}`, which saves a run in that state with those messages, each a list of blocks, and answers `messageIds`.

`RealGroupsTest` does the same for group chats, with other devices and people signed in beside the app: making, changing and deleting a group, two changes at once, a shared Space, which bots a message wakes, search, and the chat menu. It needs only the first address, as it makes all it needs through the App API, and a server with the scripted runtime (`AGENT_RUNTIME=scripted`), whose bots answer without a model: `NADI2_TEST_SERVER=http://127.0.0.1:3390 ./gradlew :shared:ui:jvmTest --tests '*RealGroupsTest'`. With `NADI2_TEST_OLD_SERVER` set to a server without the routes that change groups, on the same database and with the same secrets, it also checks that a group can only be read there. `NADI2_TEST_SHOTS` works here too.

`RealPagesTest` does the same for the Pages place on a computer: the lists of two Spaces, the next pages, search, pin and delete. It needs both addresses; its control address takes `/page {email, spaceId, botId, title, text, icon, iconColor, minutesAgo}`, which saves a page as a bot would.

`RealPluginsTest` does the same for the Added tab of Plugins, on a computer and a phone: what each Space has, "Works in", adding two quickly, which bots use a plugin in each Space, an organization's server, and a choice the server refuses. It needs a server with `POST /space-items/set`, both addresses, and `NADI2_TEST_MCP` with the address of a made-up MCP server on this computer, which the server must be allowed to reach (`MCP_ALLOW_PRIVATE_ENDPOINT=true`). Its control address takes `/plugin {email, spaceId, name}`, which saves a plugin with one server in it and answers `installId`, and `/orgserver {spaceId, name}`, which saves a server of the whole organization and answers `id`. `NADI2_TEST_SHOTS` works here too.

`RealAffiliateTest` does the same for Settings, Affiliate, on a computer and a phone: a code typed while signing up, what a payment earns, changing the code, converting, cashing out, what an admin settles, and the lists to their end. It needs both addresses, and a server with billing, Pro and Max on sale and the affiliate program on. With `NADI2_TEST_SERVER_WITHOUT_AFFILIATE` set to a server on the same database with the same secrets and the program off, it also checks that nothing of it is left there. Its control address takes `/pay {email, password, kind, plan, amountCents}` (a `plan` or `topup` paid as the payment company would report it), `/age {email, days}` (moves what the person earned that many days back), `/settle {id, status, sentMyrSen, bankReference, reason}` (an admin marks a cash out `paid` or `rejected`, answers `bankDetails`) and `/rows {email}` (what the database holds: `organizationId`, `code`, `referredBy`, `creditMicros`, and the lists `referrals`, `earnings` and `payouts`, newest first). `NADI2_TEST_SHOTS` works here too.

To see the Mac app itself on such a server, give the demo its address and an app token of a test account: `NADI2_DEMO_SERVER=http://127.0.0.1:3390 NADI2_DEMO_TOKEN=<token> ./gradlew :apps:desktop:runDemo`.

Settings has the Computers page only in a packaged app (`createDistributable`), and only with a server that has `POST /devices/pair`.

Run the shared tests on the iOS simulator (macOS only):

```sh
./gradlew :shared:core:iosSimulatorArm64Test :shared:api:iosSimulatorArm64Test :shared:data:iosSimulatorArm64Test :shared:ui:iosSimulatorArm64Test
```

Run every test on every target available on your machine:

```sh
./gradlew allTests
```

`./gradlew check` runs those tests and the Android lint checks.

## Continuous integration

`.github/workflows/ci.yml` runs on every pull request and on pushes to `main`:

| Job | Runner | What it checks |
| --- | --- | --- |
| `apple` | macOS | iOS simulator framework link, the Xcode shell and the Watch app built for the simulator without signing, the Watch tests that need no Watch, the computer helper (format, Clippy, tests), the programs for the Mac's own apps, speech and the sound of a call, `:shared:computer:test`, that no release holds the tools for developers, and the macOS desktop app (compile and `createDistributable`) |
| `jvm-android-web` | Ubuntu | Shared and CLI tests, Android debug build, desktop compile, Wasm compile |

`.github/workflows/dco.yml` runs the `dco` job, which checks that every commit in a pull request is signed off.

GitHub Actions are pinned to full commit SHAs, each followed by a version comment such as `# v7.0.1`. When you update an action, change the SHA and the version comment together.

The job names `apple`, `jvm-android-web` and `dco` are meant to be required status checks in the `main` branch protection rules. If you rename a job, update the branch protection settings too.
