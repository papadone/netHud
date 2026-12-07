# NetMonitor sensor fixtures

SensorSuite compiles the production NetMonitor and monitoring core with platform-I/O fixtures only: time, queued handlers, network metadata, preference reads and probe transport. It checks169 assertions including HUD-field independence, target/generation guards, path transitions, baselines, graph history, freshness and recovery.

```sh
NETHUD_JDK="$jdk17_dir" bash tools/run_heavy.sh python3 test/sensors.py all
NETHUD_SENSOR_VARIANT=release NETHUD_JDK="$jdk17_dir" \
  bash tools/run_heavy.sh python3 test/sensors.py all
```

Use NETHUD_SENSOR_EVIDENCE to choose an output directory. Default source projection is Development; selecting Release does not require an APK or SDK. See [testing instructions](../../docs/TESTING.md). Fixtures are excluded from APKs and do not establish Android device behavior.
