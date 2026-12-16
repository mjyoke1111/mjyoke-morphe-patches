# Security Policy

## Supported Versions

Only the current stable `v4.x` release line receives security fixes and verified patch-bundle releases.

| Version | Supported | Notes |
|---|---|---|
| `v4.x` (`main`) | Yes | Active fixes, test/lint/APK gates, Rust audit CLI, and SLSA provenance |
| `< 4.0.0` | No | Legacy bundle lines; upgrade to the latest `v4.x` release |

---

## Reporting a Vulnerability

Please **do not** open a public GitHub issue for security vulnerabilities.

Report vulnerabilities privately through **[GitHub Security Advisories](https://github.com/mjyoke1111/mjyoke-morphe-patches/security/advisories/new)**.

Include as much detail as possible:

- Affected unified bundle version (`patches-X.Y.Z.mpp`) and target APK version (`X` or `Google Photos`)
- Install mode (Standard, `NewX: Clone`, root `Mount`, or `GmsCore` non-root) and Android API level
- Reproduction steps or proof-of-concept
- Potential impact (credential exposure, IPC/WebView boundary, updater/download integrity, supply-chain integrity)

We aim to acknowledge reports within **72 hours**, validate impact promptly, and coordinate public disclosure once a fix is released.

---

## Trust & Privacy Boundaries

### 1. Non-Exported Components & Minimal Privilege
- Injected services and broadcast receivers remain internal (`android:exported="false"`) and register dynamic receivers with `Context.RECEIVER_NOT_EXPORTED` on API 33+.
- Every behavioral modification across **X Enhanced** (`79` patches) and **G Photos Ultimate** (`22` patches) is stock-first, opt-in, and reversible without re-patching.

### 2. Zero Telemetry & Blank Relay Defaults
- This repository adds **zero** third-party analytics SDKs, ad trackers, or telemetry endpoints.
- Withheld relay URLs default to blank; no X session headers leave your device through a relay unless you configure your own self-hosted URL.

### 3. Updater Integrity, WebView Safety & Diagnostic Redaction
- **Strict HTTPS & SHA-256 verification:** `ApkInstallerHelper` (`extensions/newx/src/main/java/app/morphe/extension/newx/updates/ApkInstallerHelper.java`) validates HTTPS redirects, signing certificates, and streaming SHA-256 checksums before installation.
- **Pure `evaluateJavascript` DOM translation:** `ArticleWebViewTranslator` updates text nodes without exposing `@JavascriptInterface` bridges to pages.
- **Automated log redaction:** `DiagnosticRedactor` (`extensions/gphotos/library/src/main/java/app/morphe/extension/shared/diagnostics/DiagnosticRedactor.java`) and crash log exporters strip tokens, cookies, auth headers, emails, URLs, and local filesystem paths before sharing. Always inspect logs before posting publicly.

### 4. Release Integrity & Provenance
Every release ships GitHub **SLSA Build Provenance** attestations (`actions/attest-build-provenance`). Verify any downloaded bundle locally:

```bash
gh attestation verify patches-4.3.0.mpp --repo mjyoke1111/mjyoke-morphe-patches
```

---

## Scope

- **In scope:** Kotlin bytecode patches (`patches/`), injected runtime extensions (`extensions/newx/`, `extensions/gphotos/`, `extensions/shared/`), Rust auditor (`rust/morphe-audit-fast/`), relay templates (`scripts/withheld-relay/`), and release workflows (`.github/workflows/`).
- **Out of scope:** Vulnerabilities in unmodified stock X or Google Photos binaries, upstream Morphe Manager, MicroG/GmsCore, or user-configured external endpoints.
