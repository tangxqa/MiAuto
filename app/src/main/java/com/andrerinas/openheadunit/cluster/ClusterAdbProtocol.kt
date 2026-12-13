package com.andrerinas.openheadunit.cluster

import java.util.UUID

/**
 * The ADB-side shape of the DiLink 4 cluster route.
 *
 * Kept free of Android types so the parsing and command construction can be unit tested. The
 * only route DiPlay found to the private `fission_bg_xdjaVirtualSurface` display is:
 * discover its id in `dumpsys display`, then start the host activity with
 * `am start-activity --display <id> -f 0x18000000 -n <pkg>/<activity>`.
 */
internal object ClusterAdbProtocol {

    const val DISPLAY_NAME = "fission_bg_xdjaVirtualSurface"
    const val ACTIVITY_CLASS = "com.andrerinas.openheadunit.cluster.ClusterHostActivity"
    const val EXTRA_TOKEN = "cluster_launch_token"

    private val OWNER = "owner com.xdja.containerservice (uid 1000)"
    private val SIZE = Regex("\\breal 1920 x 720\\b")
    private val DISPLAY_ID = Regex("displayId (\\d+)\"")
    private val PACKAGE = Regex("[A-Za-z_][A-Za-z0-9_]*(?:\\.[A-Za-z_][A-Za-z0-9_]*)+")

    /** The projection display's id, or null when the dump shows none or more than one. */
    fun displayId(dump: String): Int? = dump.lineSequence().mapNotNull { line ->
        if (!line.contains("mBaseDisplayInfo=DisplayInfo{\"$DISPLAY_NAME, displayId ") ||
            !SIZE.containsMatchIn(line) ||
            !line.contains(OWNER)) return@mapNotNull null
        DISPLAY_ID.find(line)?.groupValues?.get(1)?.toIntOrNull()?.takeIf { it > 0 }
    }.distinct().singleOrNull()

    fun launchCommand(packageName: String, displayId: Int, token: String, viewport: ClusterDisplayPolicy.Viewport): String {
        require(displayId > 0)
        require(PACKAGE.matches(packageName))
        require(runCatching { UUID.fromString(token).toString() == token }.getOrDefault(false))
        require(viewport.width > 0 && viewport.height > 0)
        return "am start-activity --display $displayId -f 0x18000000 " +
            "-n $packageName/$ACTIVITY_CLASS --es $EXTRA_TOKEN $token " +
            "--ei cluster.viewport.left ${viewport.left} --ei cluster.viewport.top ${viewport.top} " +
            "--ei cluster.viewport.width ${viewport.width} --ei cluster.viewport.height ${viewport.height}"
    }

    fun accepted(output: String): Boolean =
        (output.contains("Starting: Intent {") || Regex("(?m)^Status: ok\\s*$").containsMatchIn(output)) &&
            !Regex("(?i)error|exception|permission\\s*deni(?:al|ed)").containsMatchIn(output)
}
