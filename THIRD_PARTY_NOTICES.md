# Third-party notices and artwork provenance

NetHUD's project code is provided under the [MIT License](LICENSE). That license does not replace the terms of third-party artwork. This preparation preserves accepted resource bytes and adds attribution in documentation; it does not relicense third-party work or modify production resources.

## Source of interface icons: SVG Repo

The project owner confirms that the interface icons were obtained from **[SVG Repo](https://www.svgrepo.com/)**. SVG Repo is a distribution platform for multiple icon collections and licenses, not a blanket MIT grant. Consult [SVG Repo licensing](https://www.svgrepo.com/page/licensing/) and the applicable collection/resource terms when redistributing. SVG Repo states that its default license applies unless an individual icon page says otherwise; the application source here is not a standalone icon catalogue. Original download-page URLs were not retained in the accepted sources. This publication preparation adds source credit and the already established collection notices without changing accepted resource bytes.

## Solar icons — 480 Design, CC BY 4.0

Credit: **Solar Icon Set by 480 Design**. Original collection: <https://www.figma.com/community/file/1166831539721848736>. License: [Creative Commons Attribution 4.0 International](https://creativecommons.org/licenses/by/4.0/); [legal code](https://creativecommons.org/licenses/by/4.0/legalcode.en).

Solar artwork may be used, adapted and redistributed under those terms, including attribution and an indication of changes. NetHUD uses Android VectorDrawable adaptations with white stroke/fill, Android dimensions and, where applicable, adjusted/combined paths, stroke settings or groups. No endorsement by 480 Design is implied. These icons retain CC BY 4.0 rather than becoming MIT artwork.

| NetHUD file | Identified Solar source/family | Evidence |
|---|---|---|
| `res/drawable/ic_autostart.xml` | play-bold | Full path-data match |
| `res/drawable/ic_language.xml` | global-linear | Full path-data match |
| `res/drawable/ic_power.xml` | power-linear / line-duotone geometry | Full path-data match |
| `res/drawable/ic_back.xml` | undo-left-round-linear | Distinctive matching path fragments |
| `res/drawable/ic_cpu.xml` | cpu-bolt family | Matching chip paths and distinctive bolt coordinates |
| `res/drawable/ic_incoming.xml` | import-linear family | Matching bowl/arrow geometry; Android adaptation |
| `res/drawable/ic_outgoing.xml` | export-linear family | Matching bowl/arrow geometry; Android adaptation |
| `res/drawable/ic_ping.xml` | pulse family | Distinctive pulse coordinates/path fragments |
| `res/drawable/ic_show_hud.xml` | eye family | Distinctive matching path fragments |
| `res/drawable/ic_settings.xml` | settings family, provisional attribution | Similar outline construction and matching fragments; exact source revision not established |
| `variants/development/res/drawable/ic_simulation.xml` | gamepad-minimalistic-broken family | Multiple long matching path fragments |

Identification used the [Solar source catalogue](https://github.com/iconify/icon-sets/blob/master/json/solar.json) and upstream collection metadata. Full matches are stronger evidence than partial geometry matches; provisional attribution does not establish a complete chain of origin. See unresolved items below.

## Carbon overlay icon — IBM, Apache-2.0

`res/drawable/ic_overlay.xml` adapts **Carbon Design System's overlay icon**, copyright IBM Corp. and Carbon contributors, under Apache License 2.0.

- Source: <https://github.com/carbon-design-system/carbon/blob/main/packages/icons/src/svg/32/overlay.svg>
- Upstream license: <https://github.com/carbon-design-system/carbon/blob/main/LICENSE>
- License text: [LICENSES/Apache-2.0.txt](LICENSES/Apache-2.0.txt).

The path data matches upstream after ignoring separators. Adaptation: SVG converted to Android VectorDrawable with white fill, Android dimensions and an enclosing group. No geometry change is introduced by this publication preparation. No affiliation or endorsement by IBM is implied.

## Project-specific generated logo

The project owner states that the NetHUD logo was created specifically for NetHUD with generative AI. This statement applies to the five `res/mipmap-*/ic_launcher_fg.png` density variants. They are project-supplied artwork, not automatically treated as third-party icon-pack files. No third-party logo provenance was inferred from image appearance. This document does not assert exclusive copyright in AI-generated material or invent a generator/license not provided by the owner.

## Resource-license verification limits

The interface icons, including `res/drawable/ic_alert.xml`, `ic_theme.xml` and `ic_stat_nethud.xml`, have the SVG Repo source attribution above. Their individual download-page URLs and resource-specific license labels were not retained in the accepted source tree. No further per-icon origin search was performed after the owner's instruction to continue the main task.

The Solar and Carbon notices preserve the licenses actually identified. Other icons have **not** been silently relicensed under MIT. An unrecorded page/license label is an evidence limitation, not a demonstrated prohibition on publication. No specific incompatible resource has been established by this preparation. If a resource-specific condition is later supplied, retain that condition and its notices. This does not claim that every SVG Repo asset has the same license.

## Build tools and platform APIs

No third-party runtime Java library, embedded font, Android SDK/JDK binary or dependency archive is included in this repository. Android/Java APIs are supplied by the device and separately installed toolchain. Obtain SDK/JDK tools under their own licenses; the project MIT license does not license those tools. Documentation links describe requirements and do not redistribute their implementations.
