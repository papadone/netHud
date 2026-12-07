# Known limitations

- **NH-015 remains open:** verify live overlay theme updates and readability on white, black and mixed backgrounds on a device before choosing a repair. Production HUD code has not been changed for this issue. A correct theme color may still have poor contrast against content behind a transparent overlay.
- Android12/API31 is the declared minimum; compilation against API33 does not establish compatibility with every device/Android release. Foreground-service/autostart visibility can depend on system and vendor policies.
- Existing VPN state is observed; no VPN implementation or Windows client is provided.
- Probe endpoint replies are diagnostic evidence, not proof of all application connectivity or successful DNS resolution. CPU diagnostics depend on data exposed by the device.
- No production usage duration, battery consumption claim or device-test result is asserted by the initial public commit.

For NH-015, keep the same running HUD, cycle dark → light → AMOLED → dark on white/black/mixed backgrounds, record the applied theme and actual text color separately from readability/contrast, and repeat after screen off/on and configuration changes. Do not change production behavior until a device reproduction identifies the issue.
