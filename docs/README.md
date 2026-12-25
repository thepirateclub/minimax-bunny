# Documentation

This directory holds the repository documentation and README assets.

| Path | Contents |
|---|---|
| [../README.md](../README.md) | English project overview, capabilities, build and release instructions |
| [../SECURITY.md](../SECURITY.md) | Security policy, reporting and known exposure |
| [../AGENTS.md](../AGENTS.md) | Project rules and implementation conventions (Russian) |
| [../LICENSE](../LICENSE) | MIT licence |
| [badges/minimax-m4-made-with.svg](badges/minimax-m4-made-with.svg) | "Made with MiniMax M4" badge shown in the README |

## Source map

- `app/src/main/java/ru/thepirate/bunny/data/` - OAuth client, cloud gateway,
  Remote Control API, parsers, controllers and local stores.
- `app/src/main/java/ru/thepirate/bunny/ui/` - Compose screens, components,
  custom icons, theme and the Carrot garden mini-game.
- `app/src/debug/java/ru/thepirate/bunny/ui/` - the Icon check diagnostics screen,
  its navigation route and its strings; debug builds only.
- `app/src/release/java/ru/thepirate/bunny/ui/` - empty release stub, so release
  builds contain no Icon check screen.
- `app/src/test/java/ru/thepirate/bunny/` - JVM unit tests and Robolectric
  Compose behaviour tests.
- `.github/workflows/ci.yml` - CI: unit tests and debug build on pushes to `main`
  and on pull requests.
