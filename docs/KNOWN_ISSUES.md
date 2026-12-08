# Known limitations

- **NH-015 closed in 0.6.4 / NetHUD-07:** the owner confirmed successful manual device verification on 7 December 2026. HUD COLOR offers seven fixed text colors, with white as the default. The selection is saved independently of the app theme and applied to the running HUD immediately. A manually selected color can still have poor contrast against content behind a transparent overlay; choose a suitable color for the background. See the [acceptance record](07-acceptance.md).
- Android12/API31 is the declared minimum; compilation against API33 does not establish compatibility with every device/Android release. Foreground-service/autostart visibility can depend on system and vendor policies.
- Existing VPN state is observed; no VPN implementation or Windows client is provided.
- Probe endpoint replies are diagnostic evidence, not proof of all application connectivity or successful DNS resolution. CPU diagnostics depend on data exposed by the device.
- No production usage duration, battery consumption claim or device-test result is asserted by the initial public commit.

For future HUD regressions, keep the same running HUD and select each of the seven colors on white/black/mixed backgrounds. Confirm that the text changes immediately and only the selected swatch has a ring. Cycle Graphite → Light → AMOLED without changing the selected HUD color, then repeat after screen off/on, rotation and a service/application restart. Check the single-line color row above size/position in English and Russian. JVM fixtures verify preference/service wiring; the owner has accepted NetHUD-07 on a device.

Large dashboard indicators may be clipped on narrow screens or with increased system font scaling.
