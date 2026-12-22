import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import org.junit.Test;

/** 33 号方案第 3 节：无障碍服务的「有效屏」名单决定后台屏有没有节点树。 */
public class ObserverDisplaysTest {
    @Test public void readsTheListPrintedByAccessibilityManager() {
        String dump = "Accessibility Display Listener:\n    SystemUI uid: 10055\n    2 valid displays: 0, 12\n";
        assertEquals(true, ObserverDisplays.tracks(dump, 12));
        assertEquals(true, ObserverDisplays.tracks(dump, 0));
        assertEquals("编号要整个对上，1 不是 12", false, ObserverDisplays.tracks(dump, 1));
        assertEquals("私有虚拟屏不在名单里", false, ObserverDisplays.tracks("    1 valid display: 0\n", 7));
    }

    @Test public void saysNothingWhenTheListIsMissing() {
        assertNull(ObserverDisplays.tracks("", 5));
        assertNull(ObserverDisplays.tracks(null, 5));
        assertNull(ObserverDisplays.tracks("ACCESSIBILITY MANAGER (dumpsys accessibility)", 5));
    }
}
