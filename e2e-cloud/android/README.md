# Cloud Android Emulator End-User QA (`mjyoke-morphe-patches`)

This directory drives real patched APKs from the unified 101-patch bundle (`com.twitter.android.xenhanced` Clone and `app.morphe.android.apps.photos` GPhotos Ultimate) on GitHub Actions KVM Android emulators (`ubuntu-24.04` + `reactivecircus/android-emulator-runner@v2`, API 34 `x86_64`) using `callstack/agent-device`, `mobile-dev-inc/maestro` (`maestro-smoke.yaml`), and `adb`.

## Why emulator execution requires repository secrets

`mjyoke1111/mjyoke-morphe-patches` ships open-source Morphe patches (never proprietary stock X or Google Photos APKs). To patch and boot real APKs in CI, configure:

1. **Direct APK/APKM URLs**: `STOCK_X_APK_URL` (for X `12.48.1–12.51.0-prod.01`) and/or `STOCK_GPHOTOS_APK_URL` (for Google Photos `8.0.0–8.4.0`), **or**
2. **Cloudflare R2 private bucket**: `R2_ENDPOINT`, `R2_ACCESS_KEY_ID`, `R2_SECRET_ACCESS_KEY`, `R2_BUCKET` (storing `stock/x-latest.apkm` / `stock/gphotos-latest.apk`).

Optional secrets:
- `ANTHROPIC_API_KEY` / `OPENAI_API_KEY` / `OPENROUTER_API_KEY` / `GEMINI_API_KEY` (vision-driven Android exploration alongside `callstack/agent-device`).
- `X_TEST_AUTH_TOKEN` / `X_TEST_CT0` (seeded session tokens for sandboxed X journeys without bypassing anti-bot login gates).

When no stock APK secret is configured for the selected `app_target`, `.github/workflows/e2e-android-emulator.yml` outputs and uploads a **Cloud Blocker Report** (`blocker-report.json`) and fails by default (`fail_on_missing_apk: true`) rather than claiming Android E2E coverage passed.
