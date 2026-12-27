# Morphe patch release and distribution

This runbook is for `mjyoke1111/mjyoke-morphe-patches`. A `.mpp` is a patch source, not a standalone Android app. Publishing the project's patch bundle does not authorize packaging or redistributing unmodified or patched third-party APKs.

## Release

[Release](../.github/workflows/release.yml) runs semantic-release on its configured branches. Verify the release's stable tag, `.mpp`, source manifest, and provenance. Keep the existing stable release route; use the preview instead of bumping a version or generating a new release just to check a past one.

For an existing release, run **Preview exact distribution assets** in Actions with its complete stable tag (`vMAJOR.MINOR.PATCH`). The preview uses the built-in, read-scoped GitHub token. It verifies the release metadata and selected published bytes, rejects drafts/prereleases and digest mismatches, and performs no store writes. It does not create, replace, or move a release. Check each storefront separately: a check or a submission receipt does not establish a live listing.

Only `patches-<version>.mpp` is downloaded. The verification uses the digest declared by the exact GitHub release. Use `gh attestation verify <bundle> --repo mjyoke1111/mjyoke-morphe-patches` separately when validating build provenance.

## Channels and credentials

- GitHub Releases and the repository's `patches-bundle.json` are the first-party release and Morphe source. Check Add Source with the correct repository and run the supported patch/app QA before expanding distribution.
- Third-party Morphe indexes have separate policies and review. A refresh request is not proof of listing. Don't trigger an unverified external store lane.
- Obtainium and Komi cannot install a `.mpp` as an APK. Keep APK routes off unless there is independently verified redistribution authority, a qualifying package and vendor eligibility. Don't build or attach a third-party APK to make a store recognize the repository.
- `MORPHE_SIGNING_KEY` is a repo-scoped release signing secret. Don't change it or reuse another project's key; keep continuity with the published verification key. `STORE_SYNC_TOKEN` is referenced by the old directory workflow, not required for preview. Do not add it until specific destinations and permissions are approved.
