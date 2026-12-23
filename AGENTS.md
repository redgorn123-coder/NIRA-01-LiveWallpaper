# NIRA 01 Live Wallpaper — Repository Governance & Agent Operating Contract (`AGENTS.md`)

> **Scope:** `redgorn123-coder/NIRA-01-LiveWallpaper` (`com.nira.livewallpaper`, V3.5.1 / VC 22 baseline).
> **Authority:** Binding for all AI coding agents, automated reviewers, and human contributors.
> **Branch Policy:** All changes MUST go through feature branches and Pull Requests targeting `main`. Direct pushes to `main` are prohibited.

---

## 1. Module Freeze Policy — DO NOT MODIFY Without Explicit Override Approval ID

All **37 Retired/Frozen core modules** (plus their Adaptive Icon & Launcher XMLs) and all **5 V3.5.0 Closed 4-in-1 Theme Store modules** listed below are **LOCKED (`DO-NOT-MODIFY`)**.

No agent or contributor may edit, refactor, reformat, rename, or delete any locked file unless the task prompt / PR description explicitly provides a valid **Override Approval ID** (e.g., `OVERRIDE-APPROVAL-ID: <id>`) naming the exact locked file(s) authorized for change and the reason.

### 1.1 Retired / Frozen Core Modules (37 Modules + Icon XMLs)

#### Billing (4)
1. `app/src/main/java/com/nira/livewallpaper/PlayBillingManager.kt`
2. `app/src/main/java/com/nira/livewallpaper/BillingCatalog.kt`
3. `app/src/main/java/com/nira/livewallpaper/PurchaseVerifier.kt`
4. `app/src/main/java/com/nira/livewallpaper/BillingStoreUiBinder.kt`

#### Weather (4)
5. `app/src/main/java/com/nira/livewallpaper/LiveWeatherDataSource.kt`
6. `app/src/main/java/com/nira/livewallpaper/WeatherSyncWorker.kt`
7. `app/src/main/java/com/nira/livewallpaper/WeatherModels.kt`
8. `app/src/main/java/com/nira/livewallpaper/WeatherStateStore.kt`

#### Resilience & Forensics (7)
9. `app/src/main/java/com/nira/livewallpaper/SafeModeStateGuard.kt`
10. `app/src/main/java/com/nira/livewallpaper/AtomicConfigStore.kt`
11. `app/src/main/java/com/nira/livewallpaper/MediaCodecLeaseGuard.kt`
12. `app/src/main/java/com/nira/livewallpaper/BlackboxRecorder.kt`
13. `app/src/main/java/com/nira/livewallpaper/ExitForensicsCollector.kt`
14. `app/src/main/java/com/nira/livewallpaper/ManualIssueReporter.kt`
15. `app/src/main/java/com/nira/livewallpaper/NiraApplication.kt`

#### Engine & Render Core (7)
16. `app/src/main/java/com/nira/livewallpaper/DualSceneController.kt`
17. `app/src/main/java/com/nira/livewallpaper/NiraQuickTileService.kt`
18. `app/src/main/java/com/nira/livewallpaper/NightModeScheduler.kt`
19. `app/src/main/java/com/nira/livewallpaper/DirectVideoWallpaperRenderer.kt`
20. `app/src/main/java/com/nira/livewallpaper/CharacterBitmapLoader.kt`
21. `app/src/lab3d/java/com/nira/livewallpaper/FilamentCharacterRenderer.kt`
22. `app/src/everyday25d/java/com/nira/livewallpaper/FilamentCharacterRenderer.kt`

#### UI Design, Motion, Depth Clock & Smart Dock (7)
23. `app/src/main/java/com/nira/livewallpaper/NiraUiTokens.kt`
24. `app/src/main/java/com/nira/livewallpaper/ActivityMotionBus.kt`
25. `app/src/main/java/com/nira/livewallpaper/DepthClockRenderer.kt`
26. `app/src/main/java/com/nira/livewallpaper/CustomizeSheetUiBinder.kt`
27. `app/src/main/java/com/nira/livewallpaper/WidgetConfigUiBinder.kt`
28. `app/src/main/java/com/nira/livewallpaper/SmartDockStateManager.kt`
29. `app/src/main/java/com/nira/livewallpaper/SmartDockBitmapRenderer.kt`

#### Icons, Manifest & Root Gradle (8 + Adaptive Icon & Launcher XMLs)
30. `app/src/main/java/com/nira/livewallpaper/IconPackRegistry.kt`
31. `app/src/main/java/com/nira/livewallpaper/IconPackVectorRenderer.kt`
32. `app/src/main/java/com/nira/livewallpaper/HomeShortcutPinHelper.kt`
33. `app/src/main/java/com/nira/livewallpaper/IconPackUiBinder.kt`
34. `app/src/main/AndroidManifest.xml`
35. `build.gradle.kts`
36. `settings.gradle.kts`
37. `gradle.properties`

**Locked Adaptive Icon & Launcher XMLs:**
- `app/src/main/res/drawable/ic_launcher_background.xml`
- `app/src/main/res/drawable/ic_launcher_foreground.xml`
- `app/src/main/res/drawable/ic_launcher_monochrome.xml`
- `app/src/main/res/mipmap-anydpi-v26/ic_launcher.xml`
- `app/src/main/res/mipmap-anydpi-v26/ic_launcher_round.xml`
- `app/src/main/res/xml/appfilter.xml`
- `app/src/main/res/xml/drawable.xml`

### 1.2 V3.5.0 Closed 4-in-1 Theme Store Modules (5)
1. `app/src/main/java/com/nira/livewallpaper/ThemeSetManifest.kt`
2. `app/src/main/java/com/nira/livewallpaper/ThemeStoreCatalog.kt`
3. `app/src/main/java/com/nira/livewallpaper/ThemeStoreUiBinder.kt`
4. `app/src/main/java/com/nira/livewallpaper/ThemePreviewUiBinder.kt`
5. `app/src/main/assets/themes/cyber_ai_set_01/theme_set.json`

### 1.3 Protected Root Hosting, Manifest & Media Assets
Unless explicitly authorized by the user in the task request, do NOT delete or modify:
- `privacy.html`, `delete-account.html`
- `patch_manifest.json`, `stage_tuning.json`
- Root media assets (`*.png`, `*.mp4`)
- `.github/workflows/build-apk.yml`

---

## 2. Non-Negotiable Architecture & Compliance Invariants

1. **Pure Additive Expansion:** Implement new features by adding new modules, manifests, assets, or minimal wiring in non-frozen entrypoints. Never rewrite, weaken, or regress existing closed/frozen modules.
2. **Zero-PII:** Never collect, log, persist, or transmit personally identifiable information (emails, phone numbers, device serials, precise location, user file paths/names, tokens, or account identifiers) in telemetry, blackbox logs, Crashlytics, or analytics.
3. **Zero-GPS:** Never request or use `ACCESS_FINE_LOCATION`, `ACCESS_COARSE_LOCATION`, `ACCESS_BACKGROUND_LOCATION`, or any GPS/location provider. Weather uses static province/city coordinates only.
4. **Zero `QUERY_ALL_PACKAGES`:** Never add `QUERY_ALL_PACKAGES` or broad package enumeration to `AndroidManifest.xml` or code.
5. **100% Offline `NiraWallpaperService`:** `NiraWallpaperService` and all wallpaper renderers MUST remain 100% offline with zero network calls, zero HTTP clients, and zero Firebase/Cloud SDK calls.
6. **Local-Only User Media:** All user-selected photos, videos, or SAF URIs MUST stay 100% on-device. Never upload or sync user media to any remote server or cloud storage.
7. **Generic Vector Icons Only:** Icon packs and shortcuts MUST use clean, procedural/generic vector drawables only (zero third-party trademarked logos, zero heavy PNG icon bloat).
8. **Global GLSL `<= 8` Samplers:** Every OpenGL ES 2.0 fragment shader and active render pass MUST strictly stay at or below **8 texture samplers** (`<= 8` active texture units globally), and any `GL_OES_EGL_image_external` `#extension` directive MUST appear on Line 1 before `precision`.
9. **16 KB Page Size Safe (`everyday25d` Default Flavor):**
   - `everyday25d` MUST remain the default product flavor (`isDefault = true`) with `HAS_FILAMENT_3D = false` and zero Filament `.so` libraries shipped in `everyday25d`.
   - Keep `packaging.jniLibs.useLegacyPackaging = false` and ensure all native libraries shipped in `everyday25d` are Android 15/16 **16 KB memory page size** compliant.
10. **Secrets & Credentials Ban:** Never commit keystores (`*.jks`, `*.keystore`, `*.p12`), `google-services.json`, `local.properties`, `.env*`, API keys, or build outputs (`*.apk`, `*.aab`, `.gradle/`, `build/`, `app/build/`).

---

## 3. Kotlin 2.2.10 K2 Pre-Flight Lint Gate

Every added or modified `.kt` file MUST pass all 5 K2 compiler hygiene checks before commit or PR submission:

1. **0 Raw Newlines in Single-Line Strings:** No literal newline characters inside `"..."` string literals (use `\n` escape or triple-quoted `"""..."""` where appropriate).
2. **0 Forward-Reference Local Functions & 0 Recursive `val` Lambdas:** Never call a local `fun` before its declaration inside a block, and never self-reference a `val` lambda before initialization (use a named `fun` or member method instead).
3. **0 `Paint` / `Canvas` / `View` / `Intent` Property Shadowing:** Never shadow Android framework properties/receivers (e.g., `alpha`, `color`, `flags`, `width`, `height`, `action`, `data`, `type`, `extras`, `paint`, `canvas`, `view`, `intent`) inside `apply { }`, `with(...)`, or nested lambdas in ways that resolve ambiguously under Kotlin 2.2.10 K2.
4. **0 Nested `/*` in KDoc / Block Comments:** Never place `/*` inside an already open `/* ... */` or `/** ... */` comment block.
5. **Mandatory EOF Integrity Marker:** Every Kotlin, Gradle, and config file MUST end with its verified footer marker on the final line:
   - Kotlin / Gradle KTS: `// EOF_VERIFIED: <filename>`
   - Properties / YAML: `# EOF_VERIFIED: <filename>`
   - Markdown / HTML / XML: `<!-- EOF_VERIFIED: <filename> -->`

---

## 4. PR Review Failure Checklist (Automatic Reject Conditions)

A Pull Request MUST be **REJECTED / REQUEST CHANGES** immediately if ANY of the following is true:

- [ ] **Locked Module Violation:** Touches any of the 37 Retired/Frozen core modules, locked Icon XMLs, or 5 V3.5.0 closed Theme Store modules without a valid explicit `OVERRIDE-APPROVAL-ID`.
- [ ] **Direct Push / Non-Additive Regression:** Targets `main` directly or breaks/removes existing V3.1.2–V3.5.1 capabilities instead of using Pure Additive Expansion.
- [ ] **Privacy / Play Policy Violation:** Introduces PII logging, GPS/location permissions, `QUERY_ALL_PACKAGES`, network calls inside `NiraWallpaperService`, or remote upload of user media.
- [ ] **Icon / Asset Policy Violation:** Adds trademarked icons, heavy PNG icon bloat, or bundled `.mp4` files under `app/src/main/assets/`.
- [ ] **Graphics / 16 KB ABI Violation:** Exceeds `8` GLSL texture samplers globally, misplaces `#extension GL_OES_EGL_image_external : require`, breaks `everyday25d` as default flavor, or ships non-16 KB-safe native `.so` libraries in `everyday25d`.
- [ ] **K2 Pre-Flight Lint Gate Failure:** Fails any of the 5 Kotlin 2.2.10 K2 checks (raw newline in single-line string, forward-ref local fun / recursive `val` lambda, `Paint`/`Canvas`/`View`/`Intent` shadowing, nested `/*` in KDoc, or missing `EOF_VERIFIED:` marker).
- [ ] **Secret / Artifact Leak:** Stages or commits any `*.jks`, `*.keystore`, `*.p12`, `google-services.json`, `local.properties`, `.env*`, `*.apk`, `*.aab`, or Gradle `build/` output.

<!-- EOF_VERIFIED: AGENTS.md -->
