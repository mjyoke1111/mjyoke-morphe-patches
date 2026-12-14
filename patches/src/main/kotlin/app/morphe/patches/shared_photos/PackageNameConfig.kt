/*
 * Package name configuration shared by the Photos patches.
 *
 * Carved out of the removed `shared_photos.misc.gms` package, which depended on a GmsCore support
 * patch that does not exist in morphe-patches-library 2.3.3.
 */
package app.morphe.patches.shared_photos

object PackageNameConfig {
    /**
     * If true, forces the official package name (com.google.android.apps.photos).
     * Defaults to false, so the mod package (app.morphe.android.apps.photos) is active by default.
     */
    var useOfficialPackageName: Boolean = false
    var customPackageName: String = ""
    var originalVersionCode: Int = 0

    val isPackageNameChangeEnabled: Boolean
        get() = !useOfficialPackageName

    val effectivePackageName: String
        get() = if (useOfficialPackageName) "" else customPackageName

    fun resolvePackageName(fromPackageName: String, fallbackPackageName: String): String {
        return if (useOfficialPackageName) {
            fromPackageName
        } else if (customPackageName.isNotEmpty()) {
            customPackageName
        } else {
            fallbackPackageName
        }
    }
}
