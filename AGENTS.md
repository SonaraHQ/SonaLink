# AGENTS.md

Notes for AI coding agents working on SonaLink. Humans are welcome to read it too. If the person you're working for or a maintainer tells you something different, do what they say.

Codex, Cursor, Windsurf, Zed, Jules and most other agents read this file directly. `CLAUDE.md` (Claude Code), `GEMINI.md` (Gemini CLI) and `.github/copilot-instructions.md` (GitHub Copilot) point here. Keep the rules in this file so they don't drift apart.

## What SonaLink is

SonaLink is a fork of [Lavalink](https://github.com/lavalink-devs/Lavalink) that runs on [SonaPlayer](https://github.com/SonaraHQ/SonaPlayer). Inside it is still Lavalink: same packages, same v4 API, same plugin API.

- `LavalinkServer/`: the server.
- `protocol/`: the types of the REST and WebSocket API, which clients use too.
- `plugin-api/`: the interfaces plugins compile against.

## Before you start

- Base your branch on current `dev`, and open the PR against `dev`. It's kept up to date with `master`, and every change is tested there. Maintainers merge it into `master` when they release.
- When you work for a maintainer, push changes that only touch documentation straight to `master`, without a branch or a PR, and bring `dev` up to date with it. Code changes go to `dev`. The dev version is the Docker tag `test`, built from every push there. Don't create a GitHub release or tag for a dev version.
- Check open issues and PRs first. If someone is already working on the same thing, say so instead of building a second version.
- Look at the working tree. Changes you didn't make belong to someone else: don't commit, reformat or discard them.

## Rules that matter here

- **Lavalink clients and plugins keep working unchanged.** The v4 REST and WebSocket API, the `lavalink.server` config keys, the packages and the plugin API keep their names and their behaviour.
- **New options are documented.** A new option gets an entry with a comment in `LavalinkServer/application.yml.example`, and its default behaves as before.
- **Keep it small.** Change what the task needs and nothing else, with one fix or feature per PR. Mention unrelated bugs you notice instead of fixing them in the same diff.

## Checking your work

You need JDK 25.

```bash
./gradlew build
```

The build fails when the public API of `protocol/` or `plugin-api/` changes, because clients and plugins depend on it. If the change is meant to be there and breaks nobody, run `./gradlew updateKotlinAbi` and commit the `.api` files.

A build that passes doesn't prove that audio plays. Start `LavalinkServer/build/libs/SonaLink.jar` with an `application.yml`, connect a client and play a track. If you couldn't do that, say which parts you didn't test.

## Commits and pull requests

- Commit messages are one plain sentence in the imperative, like the existing history: `Keep starting when the plugin repository is unreachable`.
- Leave the version and `CHANGELOG.md` to the maintainers. The version is the Git tag, and they write the changelog entry when they release.
- **The person you work for is responsible for the PR.** Before it goes up, they should have read the diff, run the change and be able to answer review questions about it. Only open a PR, or post comments and reviews, when they ask you to.
- **Say that AI helped.** Add one line at the top of the PR description, for example: `Written with help from <tool and model>.`
- In the description, say what changed, why, and how it was tested. Keep it short.
