# Installing MJYOKE Morphe Patches

## Requirements

- **X Enhanced (`79` patches):** Android 12L+ / API 32+ (required by stock X `12.51.0-prod.01`; supported range `12.48.1–12.51.0-prod.01`) and the **complete stock X APKM**, including ABI and density splits.
- **G Photos Ultimate (`22` patches):** Android 8+ and stock Google Photos `8.0.0–8.4.0` APKM/APK. Pair with **[Morphe MicroG-RE](https://github.com/MorpheApp/MicroG-RE/releases)** for non-root installs, or disable `GmsCore support` for rooted native Play Services.
- [Morphe Manager](https://morphe.software) installed.

## Morphe Manager

1. Add [the unified patch source](https://morphe.software/add-source?github=mjyoke1111/mjyoke-morphe-patches&name=MJYOKE%20Morphe%20Patches) (or paste `github.com/mjyoke1111/mjyoke-morphe-patches` under **Morphe Manager → Sources → Add remote**).
2. Select the complete stock APKM for X or Google Photos. Do not extract and select `base.apk` alone.
3. Enable the patches you want. For X, enable at most one branding patch (`X Enhanced branding` or `NewX: Restore Twitter branding`), and optionally `NewX: Clone` (`com.twitter.android.xenhanced`) or root `Mount`.
4. Patch and install the complete output. For split output, install the base and its matching splits together; every APK must use the same signing certificate.

A standalone merged APK must include the native libraries and merged density resources. Renaming a base APK or removing split requirements from its manifest does not make it complete.

## Release artifacts & provenance

Current releases provide attested `.mpp` patch bundles (`patches-4.3.0.mpp`). The earlier pre-patched standalone APK was withdrawn: the examined file omitted all native libraries while retaining required split declarations. It is not a launch-verified standalone build.

Verify the `v4.3.0` bundle with GitHub SLSA provenance before CLI patching:

```bash
curl -fsSLO https://github.com/mjyoke1111/mjyoke-morphe-patches/releases/download/v4.3.0/patches-4.3.0.mpp
gh attestation verify patches-4.3.0.mpp --repo mjyoke1111/mjyoke-morphe-patches
```

For CLI use, select a tool version that supports full APKM input or use a split-aware merger before patching. Do not use `--continue-on-error` for a release build. Check the final package contents and launch the resulting app; successful patching, signing and unit tests alone do not verify startup.

## Startup diagnosis

- Confirm the installed package includes its ABI/density splits, or is a fully merged APK.
- Enable **NewX: Crash logs** when patching X. Notification visibility also depends on Android notification permission.
- A failure before the handler runs (class verification, class initialization, or native process failure) may produce no in-app report. Capture Android's system crash log in that case.
- Preserve the exact bundle version, selected patches, source package and Android crash trace. A previous exported APK may differ from the installed build.

With an already connected ADB device:

```bash
adb shell pm path com.twitter.android
adb logcat -b crash -d -v threadtime
```

These commands do not clear app data or existing logs. Share only the crash entry for the target app. For a cloned app (`com.twitter.android.xenhanced`) or Google Photos, substitute its package name.

See [verification evidence](VERIFICATION.md) for the limits of the existing checks.
