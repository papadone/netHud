# NetHUD-07 / 0.6.4 acceptance

On 7 December 2026 the owner confirmed that manual device verification passed
and explicitly accepted NetHUD-07 / 0.6.4. NH-015 is closed.
This records the owner's confirmation; device model, Android version and
additional device logs were not supplied.

The accepted implementation provides a single HUD COLOR / ЦВЕТ HUD row above
size and position, seven color swatches, white by default, immediate application,
persistence and independence from the app theme. No further production changes
were made during acceptance registration. Both variants are version 0.6.4 / 604.

Recorded automated checks were verified against the accepted source snapshot:
Core 108, Review 79, Sensor 169 in each source projection, DNS 89 plus 11,520
mutated packets, AppHelpers 20, source contracts 5, Simulator 102, HUD color 269,
and Python build tooling 13. The historical suite retains exactly its two
previously accepted semantic differences; the complete runner succeeded.
Both APKs passed V3 signature, alignment, manifest, resource and DEX checks.

Accepted APK SHA-256:

- `NetHUD-0.6.4-dev.apk`: `efc4a7b60e7e37de0920f36784e1de82331faac903f0b61f23b68a260c78c959`
- `NetHUD-0.6.4-release.apk`: `dbd54ab913608ad93d40cf09a0709b4c4746c2e130c35097e39b840e6401270e`

APK signing keys and the accepted APKs were not changed. The current temporary
signing certificate expires on 5 January 2027; long-term public signing remains
a separate owner decision. No v0.6.4 tag or GitHub Release is created by this
acceptance record.
