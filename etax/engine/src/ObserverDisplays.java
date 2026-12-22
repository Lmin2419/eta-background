import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 无障碍服务看不看得见某块屏（33 号方案第 3 节）。
 *
 * 安卓的 AccessibilityManagerService 只给「有效屏」建窗口列表，别人建的私有虚拟屏一律跳过
 * （AOSP 13–16 都是这条规则）。那样的屏上节点树永远是空的，等多久都没用，只能换成公开屏。
 * `dumpsys accessibility` 里的「N valid displays: 0, 5」就是这份名单。
 */
final class ObserverDisplays {
    private static final Pattern VALID = Pattern.compile("\\d+ valid displays?:([ 0-9,]*)");

    private ObserverDisplays() { }

    /** true / false：名单里有 / 没有这块屏；null：这个系统没有这份名单，不下结论。 */
    static Boolean tracks(String dump, int displayId) {
        Matcher line = VALID.matcher(dump == null ? "" : dump);
        if (!line.find()) return null;
        for (String id : line.group(1).split(",")) {
            if (id.trim().equals(Integer.toString(displayId))) return true;
        }
        return false;
    }
}
