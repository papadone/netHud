# Offline checks

Use JDK17 and Python3.9+. No Android SDK, APK, live network or emulator is required for JVM suites.

```sh
NETHUD_JDK="$jdk17_dir" NETHUD_TEST_EVIDENCE=/path/to/test-output \
  bash test.sh local
python3 test/build_tools_test.py

NETHUD_JDK="$jdk17_dir" NETHUD_SENSOR_VARIANT=release \
NETHUD_SENSOR_EVIDENCE=/path/to/release-sensor-output \
  bash tools/run_heavy.sh python3 test/sensors.py all
```

The runner executes Core108, Review79, Sensor169, DNS89 plus an 11520-packet mutation sweep, AppHelpers20, source integration contracts5, Simulator102 and HUD color695 (plus locale/layout contracts). Tooling has 16 Python tests. The original historical RegressionSuite intentionally returns exit1 with exactly two accepted differences from current channel semantics; the runner verifies their exact text/status and returns success only when they are the expected differences and the other suites pass.

- `classify(0,0,0,1,1)` now returns current channel semantics instead of historical expected4.
- Both probes failing on an otherwise live channel does not itself establish a rate FREEZE.

Sensor tests run the actual NetMonitor/core with controlled platform I/O, queues and time. Simulator tests run actual simulator/core and a verbatim extracted dashboard method in view-shaped fixtures. DNS packet fixtures exercise production parsing. Fixtures are not compiled into APKs.

Tests write evidence to `docs/evidence/<label>` unless overridden; these generated logs are ignored. Java classes use temporary directories. Production-source paths for local comparisons can be supplied with `NETHUD_SENSOR_SOURCE_ROOT`, `NETHUD_DNS_SOURCE_ROOT`, `NETHUD_APP_SOURCE_ROOT` or `NETHUD_SIM_SOURCE_ROOT`.

These suite sizes describe the included checks. They do not assert that every configuration was executed on every device. Device rendering, permissions/lifecycle behavior, network transport and HUD contrast require device verification.

The HUD color suite compiles the production settings/config and OverlayService unchanged against controlled Android I/O boundaries. It executes the color selection, swatch-state and refresh-intent methods extracted verbatim from DashboardView. It covers all presets, white defaults, preference recreation, immediate updates of the same view/service, theme/language independence, rotation, screen off/on and service recreation. It does not render the Android UI.


The Quick Settings JVM suite runs both NetMonitor projections with the real tile, control logic, OverlayService, BootReceiver, preference code, probe runners and the dashboard lifecycle methods extracted from MainActivity. It drives queued callbacks, permissions and service outcomes through Android fixtures. No sockets are opened. SystemUI, platform delivery of service starts, notification visibility, battery policy and app isolation still require device tests.
