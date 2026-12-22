# Copilot instructions

The full instructions for coding agents are in [AGENTS.md](../AGENTS.md) at the repository root. Read it before you change anything. The rules that matter most:

- Base your branch on `dev` and open the PR against `dev`: every change is tested there before a release.
- The v4 REST and WebSocket API, the config keys, the packages and the plugin API stay the same: Lavalink clients and plugins connect unchanged.
- A new option gets an entry in `LavalinkServer/application.yml.example`, and its default behaves as before.
- Build with JDK 25: `./gradlew build`. Then start the jar and play a track.
- Commit messages are one plain sentence in the imperative. Leave the version and `CHANGELOG.md` to the maintainers.
- Change only what the task needs. A person reviews and runs the change before a PR goes up, and the PR description says that AI helped.
