# Gemini / Antigravity Agent Instructions (`GEMINI.md`)

This repository is governed by [`AGENTS.md`](./AGENTS.md), which is the **single source of truth** for all module locks, architectural invariants, Kotlin 2.2.10 K2 Pre-Flight Lint Gates, and Pull Request review rules.

## Mandatory Workflow for Gemini / Antigravity

1. **Read `AGENTS.md` first** before planning, editing, or reviewing any file in this repository.
2. **Never push directly to `main`.** Always create a feature branch and submit changes via Pull Request.
3. **Strictly enforce Module Locks (`AGENTS.md` Section 1):**
   - Treat all **37 Retired/Frozen core modules** (plus locked Adaptive Icon & Launcher XMLs) and all **5 V3.5.0 Closed 4-in-1 Theme Store modules** as strictly read-only (`DO-NOT-MODIFY`).
   - Refuse any edit to a locked file unless the user explicitly provides a valid **Override Approval ID** naming the exact file(s).
4. **Enforce Pure Additive Expansion & Compliance (`AGENTS.md` Section 2):**
   - Zero-PII, Zero-GPS, Zero `QUERY_ALL_PACKAGES`, 100% Offline `NiraWallpaperService`, Local-Only user media, Generic Vector Icons only, Global GLSL `<= 8` Samplers, and 16 KB Page Size safe (`everyday25d` default flavor).
5. **Run the Kotlin 2.2.10 K2 Pre-Flight Lint Gate (`AGENTS.md` Section 3)** on every new or edited `.kt` file:
   - `0` raw newlines in single-line strings
   - `0` forward-referenced local functions or recursive `val` lambdas
   - `0` `Paint` / `Canvas` / `View` / `Intent` property shadowing
   - `0` nested `/*` inside KDoc / block comments
   - Mandatory `// EOF_VERIFIED: <filename>` marker on the last line
6. **Enforce the PR Review Failure Checklist (`AGENTS.md` Section 4):**
   - When reviewing or preparing a PR, explicitly verify every item in the PR Review Failure Checklist from `AGENTS.md`.
   - If **any** checklist item fails (locked file modified without Override Approval ID, privacy/offline/GLSL/16 KB violation, K2 lint failure, or secret/build-artifact leak), **FAIL the review / block the PR** and report the exact violating file(s) and rule(s).

<!-- EOF_VERIFIED: GEMINI.md -->
