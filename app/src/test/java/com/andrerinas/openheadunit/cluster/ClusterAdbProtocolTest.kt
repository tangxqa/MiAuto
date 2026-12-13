package com.andrerinas.openheadunit.cluster

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ClusterAdbProtocolTest {

    private fun line(displayId: Int, size: String = "real 1920 x 720", owner: String = "owner com.xdja.containerservice (uid 1000)"): String =
        "    mBaseDisplayInfo=DisplayInfo{\"${ClusterAdbProtocol.DISPLAY_NAME}, displayId $displayId\"," +
            " $size, largest app 1920 x 720, $owner, flags 0}"

    @Test
    fun `display id is read from the projection line`() {
        val dump = buildString {
            appendLine("Display Devices:")
            appendLine(line(displayId = 0, size = "real 2560 x 1600", owner = "owner android (uid 1000)"))
            appendLine(line(displayId = 13))
        }
        assertEquals(13, ClusterAdbProtocol.displayId(dump))
    }

    @Test
    fun `a line with the wrong size or owner is ignored`() {
        assertNull(ClusterAdbProtocol.displayId(line(7, size = "real 1920 x 1080")))
        assertNull(ClusterAdbProtocol.displayId(line(7, owner = "owner com.byd.containerservice (uid 1000)")))
        assertNull(ClusterAdbProtocol.displayId("mBaseDisplayInfo=DisplayInfo{\"HDMI, displayId 3\", real 1920 x 720}"))
    }

    @Test
    fun `duplicate lines for the same id still resolve`() {
        val dump = line(13) + "\n" + line(13)
        assertEquals(13, ClusterAdbProtocol.displayId(dump))
    }

    @Test
    fun `two different matching ids are ambiguous and refused`() {
        val dump = line(13) + "\n" + line(14)
        assertNull(ClusterAdbProtocol.displayId(dump))
    }

    @Test
    fun `launch command carries the display, exported component and viewport`() {
        val token = "6f4b6a3e-7a9e-4f0e-9a4b-3a2b1c0d9e8f"
        val viewport = ClusterDisplayPolicy.Viewport(left = 0, top = 144, width = 1920, height = 480)
        val command = ClusterAdbProtocol.launchCommand("com.miauto.app", 13, token, viewport)
        assertEquals(
            "am start-activity --display 13 -f 0x18000000 " +
                "-n com.miauto.app/${ClusterAdbProtocol.ACTIVITY_CLASS} " +
                "--es cluster_launch_token $token " +
                "--ei cluster.viewport.left 0 --ei cluster.viewport.top 144 " +
                "--ei cluster.viewport.width 1920 --ei cluster.viewport.height 480",
            command,
        )
    }

    @Test(expected = IllegalArgumentException::class)
    fun `launch command refuses a malformed package`() {
        ClusterAdbProtocol.launchCommand(
            "com.miauto.app; rm -rf /",
            13,
            "6f4b6a3e-7a9e-4f0e-9a4b-3a2b1c0d9e8f",
            ClusterDisplayPolicy.Viewport(0, 0, 1920, 720),
        )
    }

    @Test(expected = IllegalArgumentException::class)
    fun `launch command refuses a non-uuid token`() {
        ClusterAdbProtocol.launchCommand(
            "com.miauto.app",
            13,
            "not-a-token",
            ClusterDisplayPolicy.Viewport(0, 0, 1920, 720),
        )
    }

    @Test(expected = IllegalArgumentException::class)
    fun `launch command refuses an empty viewport`() {
        ClusterAdbProtocol.launchCommand(
            "com.miauto.app",
            13,
            "6f4b6a3e-7a9e-4f0e-9a4b-3a2b1c0d9e8f",
            ClusterDisplayPolicy.Viewport(0, 0, 0, 720),
        )
    }

    @Test
    fun `accepted recognises a started activity`() {
        assertTrue(
            ClusterAdbProtocol.accepted(
                "Starting: Intent { cmp=com.miauto.app/.cluster.ClusterHostActivity (has extras) }\n" +
                    "Status: ok\n"
            )
        )
        assertTrue(ClusterAdbProtocol.accepted("Status: ok\n"))
    }

    @Test
    fun `rejections are not mistaken for success`() {
        assertFalse(ClusterAdbProtocol.accepted("Error: Activity not started, unable to resolve Intent"))
        assertFalse(
            ClusterAdbProtocol.accepted(
                "Starting: Intent { cmp=com.miauto.app/.cluster.ClusterHostActivity }\n" +
                    "Permission Denial: starting Intent from null not exported\n"
            )
        )
        assertFalse(ClusterAdbProtocol.accepted(""))
    }
}
