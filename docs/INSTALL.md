# Installing MJYOKE1111 Morphe Patches

## Requirements

- Android API 32 or newer (Android 12L+, required by X `12.51.0-prod.01`)
- [Morphe Manager](https://morphe.software)
- The **complete stock X `12.51.0-prod.01` APKM**, including ABI and density splits

## Morphe Manager

1. Add [the patch source](https://morphe.software/add-source?github=mjyoke1111/mjyoke1111-morphe-patches).
2. Select the complete stock APKM. Do not extract and select `base.apk` alone.
3. Enable the patches you want. Use only one branding patch.
4. Patch and install the complete output. For split output, install the base and its matching splits together; every APK must use the same signing certificate.

A standalone merged APK must include the native libraries and merged density resources. Renaming a base APK or removing split requirements from its manifest does not make it complete.

## Release artifacts

Current releases provide `.mpp` patch bundles. The earlier pre-patched standalone APK was withdrawn: the examined file omitted all native libraries while retaining required split declarations. It is not a launch-verified standalone build.

For CLI use, select a tool version that supports full APKM input or use a split-aware merger before patching. Do not use `--continue-on-error` for a release build. Check the final package contents and launch the resulting app; successful patching, signing and unit tests alone do not verify startup.

## Startup diagnosis

- Confirm the installed package includes its ABI/density splits, or is a fully merged APK.
- Enable **NewX: Crash logs** when patching. Notification visibility also depends on Android notification permission.
- A failure before the handler runs (class verification, class initialization, or native process failure) may produce no in-app report. Capture Android's system crash log in that case.
- Preserve the exact bundle version, selected patches, source package and Android crash trace. A previous exported APK may differ from the installed build.

With an already connected ADB device:

```bash
adb shell pm path com.twitter.android
adb logcat -b crash -d -v threadtime
```

These commands do not clear app data or existing logs. Share only the crash entry for X. For a cloned app, substitute its package name.

See [verification evidence](VERIFICATION.md) for the limits of the existing checks.
