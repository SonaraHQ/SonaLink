# SonaLink

<img align="right" src="/branding/sonalink.webp" width=200 alt="SonaLink logo">

SonaLink is a fork of [Lavalink](https://github.com/lavalink-devs/Lavalink), a standalone audio sending node based on [SonaPlayer](https://github.com/SonaraHQ/SonaPlayer) (our fork of [Lavaplayer](https://github.com/lavalink-devs/lavaplayer)) and [Koe](https://github.com/KyokoBot/koe).
Your bot sends audio to Discord without it ever reaching any of your shards.

> [!NOTE]
> Internally SonaLink is still Lavalink: same v4 REST and WebSocket API, same packages and plugin API.
> Lavalink clients and plugins connect to it unchanged, and the [Lavalink documentation](https://lavalink.dev) applies.

## Getting started
* Download `SonaLink.jar` from the [latest release](https://github.com/SonaraHQ/SonaLink/releases/latest), or pull the Docker image `ghcr.io/sonarahq/sonalink:1` (`-alpine` and `-distroless` variants are also available). `latest` follows the latest release, `test` is built from every push to the `dev` branch
* Pick one of the [up-to-date Lavalink clients](https://lavalink.dev/clients). Advanced users can create their own using the [API documentation](https://lavalink.dev/api/)
* See the [server configuration documentation](https://lavalink.dev/configuration/) for configuring your SonaLink server
* Start it with the launcher from the same release, placed next to `SonaLink.jar` and your `application.yml`: double-click `start.bat` on Windows, run `sh start.sh` on Linux and macOS. On Alpine Linux, first rename `SonaLink-musl.jar` to `SonaLink.jar`
* Explore [available plugins](https://lavalink.dev/plugins) for extra features
* See also the Lavalink [FAQ](https://lavalink.dev/getting-started/faq)
<details>
<summary>Table of Contents</summary>

- [Changes from Lavalink](#changes-from-lavalink)
- [Features](#features)
- [Requirements](#requirements)
- [Hardware Support](#hardware-support)
- [Contributing](#contributing)
- [Changelog](#changelog)
- [Versioning policy](#versioning-policy)

</details>

## Changes from Lavalink
SonaLink is based on Lavalink 4.2.2 and includes the fixes and features of Lavalink 4.3.0 since v1.3.0.

* Pauses and skips no longer build up delay in Discord clients, which then sped playback up to catch up: RTP timestamps follow the time that passed while nothing played, and short gaps between tracks are filled with silence
* Speaking stop is sent to Discord again (`lavalink.server.sendSpeakingStop`, enabled by default)
* Uses [SonaPlayer](https://github.com/SonaraHQ/SonaPlayer) instead of Lavaplayer (since v1.1.0). It has the same API, so plugins built against Lavaplayer keep working, and adds fixes that are still waiting upstream: live lyrics keep working after seeking backwards, SoundCloud tracks play again, HTTP 308 redirects are followed, tracks are no longer cut short by a partial `Content-Length`, Ogg files with cover art play, and local files without tags get their file name as the title. See the [SonaPlayer README](https://github.com/SonaraHQ/SonaPlayer#readme) for the full list
* Java 25, Spring Boot 4.2 on Tomcat, Kotlin 2.5 and prometheus-metrics 1.10
* CPU stats and plugin metadata use JDK APIs instead of OSHI and xmlutil, which makes the jar 6 MB lighter
* Removed Lavaplayer's built-in YouTube source (use the [youtube-source plugin](https://github.com/lavalink-devs/youtube-source#plugin)) and the deprecated top-level `encodedTrack` and `identifier` fields of the player update request (use `track`)

## Features
* Support for [DAVE](https://daveprotocol.com)
* Powered by SonaPlayer
* Minimal CPU/memory footprint
* Twitch/YouTube (via [this](https://github.com/lavalink-devs/youtube-source#plugin) plugin) stream support
* Event system
* Seeking
* Volume control
* REST API for resolving Lavaplayer tracks, controlling players, and more
* Statistics (good for load balancing)
* Basic authentication
* Prometheus metrics
* Docker images
* [Plugin support](https://lavalink.dev/plugins.html)

## Requirements

* Java 25 LTS or newer required. (we recommend running the latest LTS version or newer)
* OpenJDK or Zulu running on Linux AMD64 is officially supported.

Support for other JVMs is also best-effort. Periodic CPU utilization stats are prone not to work everywhere.

## Hardware Support

SonaLink also runs on other hardware, but support is best-effort.
Here is a list of known working hardware:

| Operating System | Architecture | DAVE | Lavaplayer | JDA-NAS | Timescale | AVX2  |
|------------------|--------------|------|------------|---------|-----------|-------|
| linux            | x86-64       | ✅    | ✅          | ✅       | ✅         | ✅     |
| linux            | x86          | ✅    | ✅          | ✅       | ✅         | ✅     |
| linux            | arm          | ✅    | ✅          | ✅       | ✅         | ❌     |
| linux            | armhf        | ✅    | ✅          | ❌       | ❌         | ❌     |
| linux            | aarch32      | ✅    | ✅          | ❌       | ❌         | ❌     |
| linux            | aarch64      | ✅    | ✅          | ✅       | ✅         | ❌     |
| linux-musl       | x86-64       | ✅    | ✅          | ✅       | ✅         | ✅     |
| linux-musl       | aarch64      | ✅    | ✅          | ✅       | ✅         | ❌     |
| windows          | x86-64       | ✅    | ✅          | ✅       | ✅         | ✅     |
| Windows          | x86          | ✅    | ✅          | ✅       | ✅         | ✅     |
| Windows          | aarch64      | ✅    | ❌[^1]      | ✅       | ❌[^1]     | ❌[^1] |
| darwin           | x86-64       | ✅    | ✅          | ✅       | ✅         | ✅     |
| darwin           | aarch64e     | ✅    | ✅          | ✅       | ✅         | ❌     |

[^1]: Windows on ARM is not natively supported, but seems to work fine with x86-64 JVMs & emulation.

> [!NOTE]
> The minimum supported version for glibc in DAVE is 2.35 (Ubuntu 22.04).

## Contributing

Start from the `dev` branch and open your pull request against it. `dev` is kept up to date with `master`, and every change is tested there before a release.

## Changelog

Please see [here](CHANGELOG.md)

## Versioning policy

SonaLink follows [Semantic Versioning](https://semver.org/).

The version number is composed of the following parts:

    MAJOR breaking API changes
    MINOR new backwards compatible features
    PATCH backwards compatible bug fixes
    PRERELEASE pre-release version
    BUILD additional build metadata

Version numbers can come in different combinations, depending on the release type:

    `MAJOR.MINOR.PATCH` - Stable release
    `MAJOR.MINOR.PATCH+BUILD` - Stable release with additional build metadata
    `MAJOR.MINOR.PATCH-PRERELEASE` - Pre-release
    `MAJOR.MINOR.PATCH-PRERELEASE+BUILD` - Pre-release additional build metadata



