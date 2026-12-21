**English** · [Русский](README.ru.md)

<p align="center">
  <img src="res/mipmap-xxxhdpi/ic_launcher_fg.png" width="180" alt="NetHUD logo">
</p>

<h1 align="center">NetHUD</h1>

<p align="center">
  <b>See what your network is doing.</b><br>
  Real-time network monitoring for Android.
</p>

NetHUD puts incoming and outgoing network speed and response latency directly on your screen. Keep an eye on your connection without leaving the app you are using, and open the dashboard for a closer look at network quality.

The project began in July 2026 as a personal tool for monitoring Android connectivity. Today, NetHUD is an open-source project built around a simple idea: network diagnostics should always be within reach.

## Features

- **Live network HUD** — incoming and outgoing speed, latency, adjustable text size, position and displayed metrics.
- **Network diagnostics** — connection quality, speed drops, freezes, lost responses and connection loss.
- **Real-time charts** — traffic and latency history, P50/P95 latency and jitter.
- **Adaptive probing** — DNS and HTTPS response measurements with less frequent probing when the connection is idle.
- **Connection information** — active network type and VPN status.
- **CPU diagnostics** — application and SoC CPU usage, activity breakdown and a diagnostic report that can be copied to the clipboard.
- **Customization** — Graphite, AMOLED and Light themes, English and Russian interfaces, optional autostart.
- **Quick Settings tile** — start or stop monitoring from the Android shade and see its current state.
- **Built-in updates** — check for a new release, read the release notes and download the APK in the Release build. Development simulates updates locally.

## Screenshots

Real screenshots from a Development build running on Android. Traffic stability and response latency are measured separately; a stable flow does not imply low latency.

<p align="center">
  <img src="screenshots/dashboard-en.jpg" width="31%" alt="Stable traffic flow">
  <img src="screenshots/unstable.jpg" width="31%" alt="Unstable traffic flow">
  <img src="screenshots/freeze.jpg" width="31%" alt="Transfer freeze">
</p>

<p align="center">Stable traffic flow · Unstable traffic flow · Transfer freeze</p>

<p align="center">
  <img src="screenshots/offline.jpg" width="31%" alt="No connection">
  <img src="screenshots/settings.jpg" width="31%" alt="HUD settings">
  <img src="screenshots/cpu-diagnostics.jpg" width="31%" alt="CPU diagnostics">
</p>

<p align="center">No connection · HUD settings · CPU diagnostics</p>

## Download
[NetHUD v0.6.6 release notes](https://github.com/papadone/netHud/releases/tag/v0.6.6)


- [Release APK v0.6.6 — everyday use](https://github.com/papadone/netHud/releases/download/v0.6.6/NetHUD-0.6.6-release.apk)
- [SHA-256 checksums](https://github.com/papadone/netHud/releases/download/v0.6.6/SHA256SUMS)

## Getting started

NetHUD requires **Android 12 or later**. No root access is required, and you can use it alongside your existing VPN.

1. Download and install the [Release APK](https://github.com/papadone/netHud/releases/download/v0.6.6/NetHUD-0.6.6-release.apk). You can install it over the official v0.6.5 release.
2. Open NetHUD and grant the Android permission to display over other apps.
3. Enable the HUD and adjust its position and displayed metrics.

Add the **NetHUD** tile in Android Quick Settings to turn monitoring on or off.

In Settings, swipe up or tap the version at the bottom to open Updates. Swipe down to close the panel. Swipe left or right in Settings to return to the dashboard.

The Release build checks GitHub Releases for updates. NetHUD verifies the APK before Android asks you to confirm installation.

## Build from source

NetHUD is written in Java using Android platform APIs. The build uses Bash, Python 3.9+, JDK 17 and Android SDK 33. Gradle and Android Studio are not required.

- [Build instructions](docs/BUILDING.md)
- [Testing](docs/TESTING.md)
- [How network measurements work](docs/PROBES.md)
- [Known limitations](docs/KNOWN_ISSUES.md)

Development builds include a network simulator for testing. Release builds exclude the simulator.

## Roadmap

NetHUD is evolving from a network monitor into a network traffic manager:

- Per-app traffic monitoring and connection management.
- Application firewall and bandwidth controls.
- Integrated VPN client with custom profiles, split tunneling and multiple VPN servers.
- Management of self-hosted VPN servers.
- Windows client.

These features are planned, not yet available.

## License

NetHUD source code is available under the [MIT License](LICENSE). Third-party resources retain their respective licenses; see [Third-party notices](THIRD_PARTY_NOTICES.md).
