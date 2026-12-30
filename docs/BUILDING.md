# Building MJYOKE1111 Morphe Patches

## Requirements

- JDK 17 or newer
- Android SDK with build-tools and a platform installed
- GitHub account with `packages:read` access to the Morphe/Piko GitHub Packages registries

## Environment

```bash
export ANDROID_HOME=/path/to/android-sdk
export JAVA_HOME=/path/to/jdk
export GITHUB_ACTOR=<github-user>
export GITHUB_TOKEN=<token-with-packages-read>
```

The Gradle build reads GitHub Packages credentials from `GITHUB_ACTOR` / `GITHUB_TOKEN`
(or `gpr.user` / `gpr.key` Gradle properties).

## Build

```bash
./gradlew buildAndroid generatePatchesList
```

Artifacts:

- `patches/build/libs/patches-<version>.mpp` — patch bundle
- `patches-list.json` — machine-readable patch list

If `aapt2` fails on non-x86 hosts, point Gradle at a host-native binary:

```bash
./gradlew buildAndroid -Pandroid.aapt2FromMavenOverride=/path/to/aapt2
```

## Verify

```bash
java -jar morphe-cli.jar list-versions \
  --patches patches/build/libs/patches-<version>.mpp \
  -f com.twitter.android
```

## Release

1. Bump `version` in `gradle.properties`.
2. Run `./gradlew buildAndroid generatePatchesList`.
3. Update `patches-bundle.json` (`version`, `download_url`, `description`).
4. Commit under the project identity and push to `main`.
5. Publish the patch bundle and its metadata. A pre-patched app is a separate deliverable: verify its complete split/merged package, signature, and actual Android launch before publishing it. The existing bundle-release job does not perform that launch check.

<!-- docs-only gate check 2026-12-30 -->

<!-- docs-only gate check, second pass 2026-12-30 -->
