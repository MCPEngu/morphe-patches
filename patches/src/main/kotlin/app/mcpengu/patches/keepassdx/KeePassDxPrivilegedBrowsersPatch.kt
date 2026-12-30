package app.mcpengu.patches.keepassdx

import app.mcpengu.patches.shared.PrivilegedBrowserAllowlistUtil
import app.morphe.patcher.patch.ApkFileType
import app.morphe.patcher.patch.AppTarget
import app.morphe.patcher.patch.Compatibility
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.resourcePatch
import app.morphe.patcher.patch.stringOption

private val KEEPASSDX_FREE = Compatibility(
    name = "KeePassDX",
    packageName = "com.kunzisoft.keepass.free",
    apkFileType = ApkFileType.APK,
    appIconColor = 0x4CAF50,
    targets = listOf(AppTarget(version = null)),
)

private val KEEPASSDX_LIBRE = Compatibility(
    name = "KeePassDX (Libre)",
    packageName = "com.kunzisoft.keepass.libre",
    apkFileType = ApkFileType.APK,
    appIconColor = 0x4CAF50,
    targets = listOf(AppTarget(version = null)),
)

private val KEEPASSDX_PRO = Compatibility(
    name = "KeePassDX Pro",
    packageName = "com.kunzisoft.keepass.pro",
    apkFileType = ApkFileType.APK,
    appIconColor = 0x4CAF50,
    targets = listOf(AppTarget(version = null)),
)

@Suppress("unused")
val keePassDxPrivilegedBrowsersPatch = resourcePatch(
    name = "Allow patched browser passkeys",
    description =
        "Adds patched/cloned browsers to KeePassDX's " +
            "assets/passkeys_privileged_apps_community.json allowlist.",
    default = true,
) {
    compatibleWith(KEEPASSDX_FREE)
    compatibleWith(KEEPASSDX_LIBRE)
    compatibleWith(KEEPASSDX_PRO)

    val browserPackages by stringOption(
        key = "browserPackages",
        default = PrivilegedBrowserAllowlistUtil.DEFAULT_BROWSER_PACKAGES,
        title = "Browser package names",
        description = "Comma-separated browser package names to trust for Passkeys.",
    )

    val certSha256Fingerprints by stringOption(
        key = "certSha256Fingerprints",
        default = PrivilegedBrowserAllowlistUtil.DEFAULT_CERT_SHA256,
        title = "Signing certificate SHA-256 fingerprints",
        description = "Comma-separated colon-hex SHA-256 certificate fingerprints to trust.",
    )

    execute {
        val target = get("assets/passkeys_privileged_apps_community.json", copy = true)
        if (!target.isFile) {
            throw PatchException(
                "assets/passkeys_privileged_apps_community.json not found in KeePassDX APK.",
            )
        }
        val pkgs = PrivilegedBrowserAllowlistUtil.parseCsv(
            browserPackages ?: PrivilegedBrowserAllowlistUtil.DEFAULT_BROWSER_PACKAGES,
        )
        val certs = PrivilegedBrowserAllowlistUtil.parseCsv(
            certSha256Fingerprints ?: PrivilegedBrowserAllowlistUtil.DEFAULT_CERT_SHA256,
        )
        val updated = PrivilegedBrowserAllowlistUtil.mergeIntoAppsJson(
            target.readText(Charsets.UTF_8),
            pkgs,
            certs,
        )
        target.writeText(updated, Charsets.UTF_8)
    }
}
