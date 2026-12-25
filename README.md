# MiniMax Bunny

[![CI](https://github.com/thepirateclub/minimax-bunny/actions/workflows/ci.yml/badge.svg)](https://github.com/thepirateclub/minimax-bunny/actions/workflows/ci.yml)
[![License: MIT](https://img.shields.io/badge/License-MIT-yellow.svg)](LICENSE)
![Made with MiniMax M4](docs/badges/minimax-m4-made-with.svg)

MiniMax Bunny is an unofficial Android client for working with MiniMax Code
conversations on a computer through Remote Control. It is not an official
MiniMax product and is not affiliated with or endorsed by MiniMax: the package
name is `ru.thepirate.bunny` and the application is an independent project.

A computer running MiniMax Code is required for normal operation: Remote
Control pairing, PC chats, projects, task history, the model list and model
selection all work through the paired PC. The app talks to the MiniMax cloud
gateway used by the MiniMax Code desktop client. That gateway is not a
documented public API: endpoints, payloads and request signing can change or
stop working at any time.

**Documentation navigation - [docs/README.md](docs/README.md).**
**Security policy - [SECURITY.md](SECURITY.md).**
**Developer rules - [AGENTS.md](AGENTS.md).**

## Contents

- [Capabilities](#capabilities)
- [Requirements](#requirements)
- [Quick start](#quick-start)
- [Release builds and signing](#release-builds-and-signing)
- [How it works](#how-it-works)
- [Limitations and disclaimers](#limitations-and-disclaimers)
- [Project layout](#project-layout)
- [Development and verification](#development-and-verification)
- [Documentation](#documentation)
- [Licence](#licence)

## Capabilities

| Area | What is implemented |
|---|---|
| Sign-in | OAuth 2.0 Device Authorization Flow with PKCE S256 on the MiniMax account host; the user opens the browser link and confirms the code; tokens stay in private SharedPreferences and are never logged |
| Chat | Main dialog on the paired PC (and a secondary cloud chat mode when no PC is paired): streaming answer over SSE, readable step descriptions in plain language, wait card with the current step, last actions, timer and average answer time |
| Waiting game | Optional "Carrot garden" mini-game offered from 20 seconds of waiting for an answer: a 7x6 board, seeded levels verified as solvable by a BFS solver, touch swipe and on-screen controls |
| Projects | PC project spaces with nested task chats, activity sections, counters, statuses, relative time and search; projects are created on the PC because the phone API has no create-project route |
| History | Flat list of spawned tasks (Bunny assignments, local and background tasks, child tasks) from the real `assignment` and `purpose` fields, with an open task screen and its real conversation |
| Remote Control | Pairing wizard for the PC (4-digit code, connection check through a chat on the PC and verification of the main chat), connected PC screen, and the paired computer's main dialog chat on the Chat screen; PC task chats open from Projects and History |
| Models | Catalog loaded only from the paired PC; assistant model selection is applied on the PC through `PUT /remote-control/models/select` and saved only after success; reasoning effort or on/off switch depending on the model; honest error panel when the catalog cannot be loaded |
| Interface | English and Russian, light and dark Material 3 themes, custom linear icon set; no analytics, no advertising and no third-party service SDKs (the HTTP client is OkHttp) |
| Placeholders | Tasks, Model mode and Schedule task are empty placeholder routes and are not reachable from the menu or settings |

## Requirements

| Item | Requirement |
|---|---|
| Android | 8.0 (API 26) or newer; `compileSdk` and `targetSdk` are 36 |
| Computer | A PC with MiniMax Code and Remote Control enabled; required for pairing, PC chats, projects, history, the model list and model selection |
| Account | MiniMax account for the OAuth device flow sign-in |
| Build JDK | JDK 17 or newer (the project targets Java 17 bytecode) |
| Android SDK | Platform 36; the SDK location is taken from `ANDROID_HOME` |
| Gradle | Gradle wrapper 9.8.1 with Android Gradle Plugin 9.5.0 and Kotlin 2.5.0 |

## Quick start

### Build a debug APK

```powershell
.\gradlew.bat assembleDebug
```

```sh
./gradlew assembleDebug
```

The result is `app/build/outputs/apk/debug/app-debug.apk`. Debug builds include
the internal diagnostics screen **Settings - Diagnostics - Icon check** used
while working on icons and game art. That screen is compiled out of release
builds.

### Run unit tests

```powershell
.\gradlew.bat testDebugUnitTest
```

```sh
./gradlew testDebugUnitTest
```

The tests are JVM tests, including Robolectric and Compose UI behaviour tests.
No device or emulator is required. Instrumented tests are not present yet.

## Release builds and signing

Release signing material is never stored in the repository. The Gradle build
reads it from a properties file with these keys:

```properties
storeFile=/absolute/path/to/bunny-release.p12
storePassword=change-me
keyAlias=bunny
keyPassword=change-me
```

Keep the keystore and the properties file outside the working tree and pass
the path explicitly. The build also reads an ignored `signing.properties` file
from the repository root if it exists, but keeping the material outside the
tree is recommended.

```powershell
$env:BUNNY_SIGNING_PROPERTIES = 'H:/path/to/keystore.properties'
.\gradlew.bat assembleRelease
```

```sh
BUNNY_SIGNING_PROPERTIES=/path/to/keystore.properties ./gradlew assembleRelease
```

The same path can be passed as `-Pbunny.signing.properties=/path/to/keystore.properties`
(quote the argument in PowerShell because of the dots). The signed APK is written
to `app/build/outputs/apk/release/app-release.apk`. Without signing properties
the release build produces an unsigned APK only. Keys, passwords and
properties files are excluded by `.gitignore` (`*.jks`, `*.keystore`,
`signing.properties`, `keystore.properties`).

Verify a built APK before publishing it:

```sh
apksigner verify --verbose --print-certs app/build/outputs/apk/release/app-release.apk
```

Release APKs are attached to GitHub Releases. A release build and a debug build
use different signing keys, so one cannot be installed as an update over the
other; remove the old build first or install cleanly if you switch between them.

## How it works

The application is a single Android Activity written in Kotlin with Jetpack
Compose and Material 3. It has the `INTERNET` permission only, with no
background services, no analytics and no advertising; the network layer uses
OkHttp.

- **Account sign-in.** OAuth 2.0 Device Authorization Flow with PKCE S256 on
  `https://account.minimax.io/oauth2/*`. Login, password and confirmation are
  entered by the user in the browser. Access and refresh tokens are stored only
  in the private `bunny_auth` SharedPreferences and are never logged; tokens
  from the PC are never copied.
- **Cloud chats.** Requests go to the MiniMax cloud gateway used by the desktop
  client (`https://code.minimax.io/minimax-cloud/api/v1/...` and the
  `https://agent-stream.minimax.io/minimax-cloud/api/v1/...` SSE stream) with
  request signing that mirrors the desktop client. This is an observed,
  undocumented interface, not a published API contract.
- **Remote Control.** Pairing, PC chats, projects, task history, the model
  catalog and assistant model selection use the Remote Control gateway at
  `https://agent.minimax.io/minimax-cloud/api/v1/remote-control/...` and its
  stream at `https://agent-stream.minimax.io/minimax-cloud/api/v1/remote-control/...`.
  The phone does not change the task model; only the assistant model selected on
  the PC.
- **State and privacy.** OAuth tokens live only in the private `bunny_auth`
  SharedPreferences. Reply timing statistics and the mini-game record live in
  `bunny_stats`, the interface language in `bunny_language`, model preferences
  in `bunny_models`, and onboarding and Remote Control state in `bunny_onboarding`,
  `bunny_rc`, `bunny_rc_main` and `bunny_rc_check`. Chat messages are kept in
  memory for the current app session. Nothing is sent anywhere except the
  MiniMax hosts `account.minimax.io`, `code.minimax.io`, `agent.minimax.io` and
  `agent-stream.minimax.io`.

## Limitations and disclaimers

- **Unofficial client.** This is not an official MiniMax application and it is
  not supported by MiniMax.
- **Undocumented gateway.** The cloud endpoints and their signing were taken
  from the behaviour of the desktop client. They are not a documented public
  API and may change, rate-limit, break compatibility or be disabled at any
  time. There is no compatibility guarantee.
- **PC required.** Normal operation needs a running MiniMax Code desktop
  application with Remote Control enabled: pairing, PC chats, projects,
  history, the model catalog and model selection all depend on it. The secondary
  cloud chat mode without a PC still needs a MiniMax account and the same
  undocumented gateway.
- **Desktop updates.** A new MiniMax Code release can change routes, payloads or
  model fields; the app reports failures honestly instead of substituting a
  different list or a fake success, but it may need an update to match.
- **Placeholders.** Tasks, Model mode and Schedule task screens are not
  implemented.
- **Testing scope.** Only JVM and Robolectric tests are present; there are no
  instrumented tests on a real device in this repository.

## Project layout

All paths are relative to the repository root.

- `app/src/main/java/ru/thepirate/bunny/MainActivity.kt` - single Activity entry point.
- `app/src/main/java/ru/thepirate/bunny/data/` - OAuth, cloud gateway, Remote Control API, parsers and stores.
- `app/src/main/java/ru/thepirate/bunny/ui/` - Compose screens, components, icons, theme and the mini-game.
- `app/src/main/res/` - strings (English and Russian), themes, launcher icons and game art.
- `app/src/debug/java/ru/thepirate/bunny/ui/` - Icon check screen, its debug-only route and strings.
- `app/src/release/java/ru/thepirate/bunny/ui/` - release stub without the diagnostics screen.
- `app/src/test/java/ru/thepirate/bunny/` - JVM unit and Robolectric Compose behaviour tests.
- `docs/badges/` - README badges.
- `.github/workflows/ci.yml` - CI workflow.

## Development and verification

```sh
./gradlew testDebugUnitTest
./gradlew assembleDebug
```

CI runs the same two commands on pushes to `main` and on pull requests, see
[.github/workflows/ci.yml](.github/workflows/ci.yml).

Project rules from [AGENTS.md](AGENTS.md) apply to changes: only Bunny
functionality, UI strings in `app/src/main/res/values/strings.xml` and
`app/src/main/res/values-ru/strings.xml`, source files up to 500 lines, and no
product dependencies or manifest changes for tests. Compose UI test and
Robolectric are allowed in `testImplementation` only; in this project they are
used for the JVM behaviour tests. The release build contains no Icon check
screen, route or string resources: those live in the `src/debug` source set,
while `src/release` provides an empty variant stub.

## Documentation

| Document | Contents |
|---|---|
| [docs/README.md](docs/README.md) | Documentation navigation and repository map |
| [SECURITY.md](SECURITY.md) | Security scope, reporting and known exposure |
| [AGENTS.md](AGENTS.md) | Project rules and implementation conventions (Russian) |
| [LICENSE](LICENSE) | MIT licence |
| [docs/badges/minimax-m4-made-with.svg](docs/badges/minimax-m4-made-with.svg) | "Made with MiniMax M4" README badge |

## Licence

[MIT](LICENSE). MiniMax, MiniMax Code and MiniMax M4 are names of their
respective owners; this project is unofficial and independent.
