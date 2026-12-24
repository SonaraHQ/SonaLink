# SonaLink

<img align="right" src="/branding/sonalink.webp" width=200 alt="SonaLink logo">

SonaLink is a standalone server that sends audio to Discord, so the audio never passes through your bot. It is a fork of [Lavalink](https://github.com/lavalink-devs/Lavalink), built on [SonaPlayer](https://github.com/SonaraHQ/SonaPlayer) and [Koe](https://github.com/KyokoBot/koe).

It keeps Lavalink's v4 REST and WebSocket API and its plugin API: your client and your plugins connect unchanged.

Full documentation: **[docs.sonarahq.dev](https://docs.sonarahq.dev/get-started.html)**

## Getting started

Create an `application.yml` from the [example configuration](LavalinkServer/application.yml.example) and change the password. Then start the server.

With Docker, from the folder of that file:

```bash
docker run -d --name sonalink -p 2333:2333 -v ./application.yml:/opt/Lavalink/application.yml ghcr.io/sonarahq/sonalink:1
```

With Java 25 or newer, download `SonaLink.jar` and `start.bat` or `start.sh` from the [latest release](https://github.com/SonaraHQ/SonaLink/releases/latest) into the same folder. Double-click `start.bat` on Windows, or run `sh start.sh` on Linux and macOS. On Alpine Linux, download `SonaLink-musl.jar` and rename it to `SonaLink.jar`.

Then connect any [Lavalink client](https://lavalink.dev/clients). The [SonaLink page](https://docs.sonarahq.dev/sonalink.html) lists the other Docker tags, and [Move from Lavalink](https://docs.sonarahq.dev/from-lavalink.html) helps you replace an existing server.

## Changes from Lavalink

SonaLink includes the fixes and features of Lavalink 4.3.0.

- Pauses, skips and gaps between tracks no longer build up delay in Discord clients, which then sped playback up to catch up.
- Discord gets the speaking stop signal again (`lavalink.server.sendSpeakingStop`, on by default).
- [SonaPlayer](https://github.com/SonaraHQ/SonaPlayer#readme) replaces Lavaplayer, with fixes that are still waiting upstream. Plugins built against Lavaplayer keep working.
- The server starts when a plugin repository is unreachable, and keeps the installed plugin.
- It runs on Java 25, Spring Boot 4.2 and Kotlin 2.5.
- The built-in YouTube source is gone: use the [youtube-source plugin](https://github.com/lavalink-devs/youtube-source#plugin). So are the deprecated top-level `encodedTrack` and `identifier` fields of the player update: use `track`.

The [changelog](CHANGELOG.md) covers each release.

## Hardware Support

Linux on AMD64 with OpenJDK or Zulu is the supported platform. Others work on a best-effort basis:

| Operating System | Architecture | DAVE | Lavaplayer | JDA-NAS | Timescale | AVX2  |
|------------------|--------------|------|------------|---------|-----------|-------|
| Linux            | x86-64       | ✅    | ✅          | ✅       | ✅         | ✅     |
| Linux            | x86          | ✅    | ✅          | ✅       | ✅         | ✅     |
| Linux            | arm          | ✅    | ✅          | ✅       | ✅         | ❌     |
| Linux            | armhf        | ✅    | ✅          | ❌       | ❌         | ❌     |
| Linux            | aarch32      | ✅    | ✅          | ❌       | ❌         | ❌     |
| Linux            | aarch64      | ✅    | ✅          | ✅       | ✅         | ❌     |
| Linux musl       | x86-64       | ✅    | ✅          | ✅       | ✅         | ✅     |
| Linux musl       | aarch64      | ✅    | ✅          | ✅       | ✅         | ❌     |
| Windows          | x86-64       | ✅    | ✅          | ✅       | ✅         | ✅     |
| Windows          | x86          | ✅    | ✅          | ✅       | ✅         | ✅     |
| Windows          | aarch64      | ✅    | ❌[^1]      | ✅       | ❌[^1]     | ❌[^1] |
| macOS            | x86-64       | ✅    | ✅          | ✅       | ✅         | ✅     |
| macOS            | aarch64e     | ✅    | ✅          | ✅       | ✅         | ❌     |

[^1]: Windows on ARM is not natively supported, but seems to work fine with x86-64 JVMs & emulation.

> [!NOTE]
> The minimum supported version for glibc in DAVE is 2.35 (Ubuntu 22.04).

## Contributing

Start from the `dev` branch and open your pull request against it.
