/*
 * Constants for the Google Photos patch set.
 *
 * Carved out of the removed `googlephotos.misc.gms` package, which depended on a GmsCore
 * support patch that does not exist in morphe-patches-library 2.3.3. Only the values that the
 * remaining Photos patches actually use are kept here.
 */
package app.morphe.patches.googlephotos.misc

internal object Constants {
    const val PHOTOS_PACKAGE_NAME = "com.google.android.apps.photos"
    const val MORPHE_PHOTOS_PACKAGE_NAME = "app.morphe.android.apps.photos"

    const val PHOTOS_MAIN_ACTIVITY_CLASS_TYPE =
        "Lcom/google/android/apps/photos/home/HomeActivity;"

    const val PHOTOS_APPLICATION_CLASS_TYPE =
        "Lcom/google/android/apps/photos/PhotosRoot_Application;"

    /**
     * SHA-1 of the official release certificate.
     */
    const val PHOTOS_PACKAGE_SIGNATURE = "24bb24c05e47e0aefa68a58a766179d9b613a600"
}
