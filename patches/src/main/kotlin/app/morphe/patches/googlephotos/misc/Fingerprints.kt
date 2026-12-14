/*
 * Shared Google Photos entry point fingerprints.
 *
 * Carved out of the removed `googlephotos.misc.gms` package. Only the two application/activity
 * entry points are kept, since the GmsCore support patch they were shipped with cannot be ported
 * to morphe-patches-library 2.3.3.
 */
package app.morphe.patches.googlephotos.misc

import app.morphe.patcher.Fingerprint

internal object PhotosApplicationOnCreateFingerprint : Fingerprint(
    definingClass = Constants.PHOTOS_APPLICATION_CLASS_TYPE,
    name = "onCreate",
    returnType = "V",
    parameters = listOf(),
)

internal object HomeActivityOnCreateFingerprint : Fingerprint(
    definingClass = Constants.PHOTOS_MAIN_ACTIVITY_CLASS_TYPE,
    name = "onCreate",
    returnType = "V",
    parameters = listOf("Landroid/os/Bundle;"),
)
