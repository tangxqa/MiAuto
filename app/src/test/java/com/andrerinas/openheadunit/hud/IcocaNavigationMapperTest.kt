package com.andrerinas.openheadunit.hud

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class IcocaNavigationMapperTest {

    private fun input(
        operation: String? = "左转",
        distance: String? = "500",
        unit: String? = "米",
        navigating: Boolean = true,
        title1: String? = null,
        title2: String? = null,
        where: String? = null,
    ) = IcocaNavigationMapper.Input(navigating, operation, distance, unit, title1, title2, where)

    @Test fun `left and right operations keep their direction`() {
        assertEquals(2, IcocaNavigationMapper.from(input("左转"))!!.clusterIcon)
        assertEquals(3, IcocaNavigationMapper.from(input("向右转弯"))!!.clusterIcon)
        assertEquals(2, IcocaNavigationMapper.from(input("Turn left"))!!.clusterIcon)
        assertEquals(3, IcocaNavigationMapper.from(input("turn right"))!!.clusterIcon)
    }

    @Test fun `slight sharp u-turn and straight instructions use distinct icons`() {
        assertEquals(BydNavigationMapper.codes(3)!!.cluster, IcocaNavigationMapper.from(input("向左前方行驶"))!!.clusterIcon)
        assertEquals(BydNavigationMapper.codes(4)!!.cluster, IcocaNavigationMapper.from(input("靠右"))!!.clusterIcon)
        assertEquals(BydNavigationMapper.codes(9)!!.cluster, IcocaNavigationMapper.from(input("急左转"))!!.clusterIcon)
        assertEquals(BydNavigationMapper.codes(12)!!.cluster, IcocaNavigationMapper.from(input("向右掉头"))!!.clusterIcon)
        assertEquals(BydNavigationMapper.codes(1)!!.cluster, IcocaNavigationMapper.from(input("直行"))!!.clusterIcon)
    }

    @Test fun `roundabout enter and exit carry the exit number`() {
        assertEquals(11, IcocaNavigationMapper.from(input("进入环岛"))!!.clusterIcon)
        val exit = IcocaNavigationMapper.from(input("环岛第2个出口驶出"))!!
        assertEquals(26, exit.gaodeIcon)
        assertEquals(2, exit.roundaboutExit)
        assertEquals(26, IcocaNavigationMapper.from(input("take exit 2"))!!.gaodeIcon)
    }

    @Test fun `destination and unknown instructions`() {
        assertEquals(48, IcocaNavigationMapper.from(input("到达目的地"))!!.gaodeIcon)
        assertNull(IcocaNavigationMapper.from(input("请沿导航行驶")))
        assertNull(IcocaNavigationMapper.from(input(null)))
    }

    @Test fun `distance parses the sent unit and refuses unknown ones`() {
        assertEquals(500, IcocaNavigationMapper.meters("500", "米"))
        assertEquals(1_200, IcocaNavigationMapper.meters("1.2", "公里"))
        assertEquals(1_200, IcocaNavigationMapper.meters("1,2 km", null))
        assertEquals(2_000, IcocaNavigationMapper.meters("2km", null))
        assertEquals(1_609, IcocaNavigationMapper.meters("1", "mi"))
        assertEquals(500, IcocaNavigationMapper.meters("500", null))
        assertNull(IcocaNavigationMapper.meters("500", "steps"))
        assertNull(IcocaNavigationMapper.meters("", "米"))
        assertNull(IcocaNavigationMapper.meters(null, "米"))
        assertNull(IcocaNavigationMapper.meters("-3", "米"))
    }

    @Test fun `navigation boundary`() {
        assertNull(IcocaNavigationMapper.from(input(navigating = false)))
        // A known turn without a usable distance must stay hidden rather than show a wrong number.
        assertNull(IcocaNavigationMapper.from(input(distance = null, unit = null)))
        assertEquals(0, IcocaNavigationMapper.from(input(distance = "0", unit = "米"))!!.distanceMeters)
    }

    @Test fun `road prefers title2 and skips a copy of the operation`() {
        assertEquals("Next road", IcocaNavigationMapper.from(input(title1 = "左转", title2 = "Next road"))!!.road)
        assertEquals("Main street", IcocaNavigationMapper.from(input(title1 = "Main street"))!!.road)
        assertEquals("", IcocaNavigationMapper.from(input(title1 = "左转"))!!.road)
    }

    @Test fun `chinese exit numerals are understood`() {
        assertEquals(3, IcocaNavigationMapper.exitNumber("第三个出口"))
        assertEquals(10, IcocaNavigationMapper.exitNumber("第十个出口"))
        assertNull(IcocaNavigationMapper.exitNumber("进入环岛"))
    }
}
