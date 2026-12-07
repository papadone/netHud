# NetHUD

Lightweight network HUD overlay for Android — real-time speed, latency, channel quality.

NetHUD displays network measurements above other apps and provides a dashboard with traffic, latency and channel-quality history. Requires Android 12 (API 31) or newer. The accepted source baseline is NetHUD-06.3; APK metadata remains `versionName 0.1`, `versionCode 1`.

## Features

- Movable HUD with incoming/outgoing speed and latency; configurable visibility, font size and position.
- Dashboard charts for traffic and latency, with P50/P95 and jitter statistics.
- Channel states: stable, degraded, throughput freeze, unavailable, and insufficient data.
- UDP DNS response timing and HTTPS response timing. These measurements are application-level probes rather than ICMP ping. A valid DNS error response still counts as a server reply; it does not mean the domain resolved.
- Network path/interface tracking and visibility of the existing VPN state. NetHUD does not create or manage a VPN connection.
- Process/SoC CPU diagnostics and a user-triggered report copied to the clipboard.
- English/Russian UI and dark, light and AMOLED themes.
- Foreground-service monitoring, optional boot autostart, and a one-time optional notification-permission request on Android 13+.
- Development-only deterministic network simulator with 12 scenarios and five event injections. Release excludes simulator code/resources and periodic PERF logging before compilation; user diagnostics remain available.

HUD field switches control what is displayed; monitoring continues independently.

## Getting started

Build an APK using [the build instructions](docs/BUILDING.md), install it on your device, then open NetHUD. Enable **Display over other apps** in Android settings and turn on **Show HUD**. Configure the displayed fields and position. Boot autostart requires both the autostart setting and a visible HUD with overlay permission; device power/background policies can affect it.

On Android 13+, notification permission controls visibility of the existing service notification. Denying or dismissing it does not gate HUD startup, monitoring or boot autostart. Change the choice later in Android's notification settings.

## Build and test

The project uses Bash, Python 3 and JDK 17 with Android API 33 / Build Tools 33.0.2. It builds without Gradle or Android Studio.

```sh
# Configure SDK/JDK/signing paths first; see docs/BUILDING.md.
bash build.sh Development
bash build.sh Release

# Offline JVM and tooling checks; see docs/TESTING.md.
NETHUD_JDK="$jdk17_dir" bash test.sh local
python3 test/build_tools_test.py
```

Development and Release use the same package ID (`com.nethud.app`) and replace each other on a device when signing certificates are compatible. No signing key or prebuilt APK is distributed in this source repository.

## Measurements and limitations

See [probe behavior](docs/PROBES.md) and [known limitations](docs/KNOWN_ISSUES.md). HUD contrast/theme behavior on light and dark backgrounds still requires device verification (NH-015). Source-level checks and Android compilation do not establish device compatibility or battery/performance characteristics.

Development is documentarily traceable to **27 July 2026**, as stated by the project owner. The public Git history starts with this initial public commit; no earlier commit dates or operational track record are asserted.

## License

NetHUD code is distributed under the [MIT License](LICENSE). SVG Repo source attribution, identified third-party terms and the limits of resource-license verification are documented in [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md); those terms are not replaced by MIT.

## По-русски

NetHUD — сетевой HUD для Android 12+: скорость, задержки, качество канала, графики и диагностика CPU. Интерфейс поддерживает русский и английский языки. Development содержит симулятор, Release исключает его код и ресурсы. Сборка описана в [BUILDING.md](docs/BUILDING.md). Для HUD нужно разрешение «Поверх других приложений»; разрешение уведомлений не блокирует мониторинг. Проверка цвета и контраста HUD на устройстве остаётся открытой (NH-015). Версия APK сохранена 0.1/1; публичный Git не воспроизводит внутреннюю историю разработки задним числом.
