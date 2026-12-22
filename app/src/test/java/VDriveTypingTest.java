import android.app.Application;
import android.content.ClipData;
import android.content.Context;
import android.view.InputEvent;
import android.view.KeyEvent;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import static org.junit.Assert.*;

/** 后台屏写字：没有无障碍节点、输入法又不归后台应用时，靠剪贴板 + 按屏送的「粘贴」键。 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 36, application = Application.class)
public class VDriveTypingTest {
    public static class DisplayRoute {
        static final List<Integer> displays = new ArrayList<>();
        public static void setDisplayId(int display) { displays.add(display); }
    }
    static class Worker extends VDriveWorker {
        final List<String> keys = new ArrayList<>();
        ClipData clip = ClipData.newPlainText("用户复制的", "快递单号 123");
        String pasted;
        Boolean moved = true;
        boolean copiesMeanwhile, readable = true;
        JSONObject observer = json("{\"ok\":false,\"code\":\"NO_EDITABLE\"}");
        Worker(Context context) throws Exception {
            super(context); work.removeCallbacksAndMessages(null); displayId = 7;
            keySetDisplay = DisplayRoute.class.getMethod("setDisplayId", int.class);
        }
        static JSONObject json(String text) { try { return new JSONObject(text); } catch (Exception e) { throw new AssertionError(e); } }
        @Override DisplayGeometry geometry(int did) { return new DisplayGeometry(1080, 2376, 0, did, 420); }
        @Override boolean hasTaskOnDisplay() { return true; }
        @Override void sleepCancellable(long ms) { }
        @Override JSONObject proxyA11y(JSONObject request, int timeout) {
            return "input_state".equals(request.optString("cmd")) ? json("{\"ok\":true,\"ready\":true}") : observer;
        }
        @Override void injectEvent(InputEvent event) {
            KeyEvent key = (KeyEvent) event;
            if (key.getAction() != KeyEvent.ACTION_DOWN) return;
            keys.add((key.isCtrlPressed() ? "Ctrl+" : "") + name(key.getKeyCode()));
            if (key.getKeyCode() == KeyEvent.KEYCODE_PASTE) {
                pasted = clip.getItemAt(0).getText().toString();
                assertTrue(clip.getDescription().getExtras().getBoolean("android.content.extra.IS_SENSITIVE"));
                if (copiesMeanwhile) clip = ClipData.newPlainText("别处", "用户刚复制的");
            }
        }
        private static String name(int code) {
            switch (code) {
                case KeyEvent.KEYCODE_A: return "A";
                case KeyEvent.KEYCODE_DEL: return "DEL";
                case KeyEvent.KEYCODE_ENTER: return "ENTER";
                case KeyEvent.KEYCODE_PASTE: return "PASTE";
                default: return String.valueOf(code);
            }
        }
        @Override Boolean frameMoved(int did, long holdMs) { return moved; }
        @Override ClipData readClip() { return readable ? clip : null; }
        @Override boolean writeClip(ClipData next) { clip = next; return true; }
        @Override String clipLabel() { return clip == null ? null : String.valueOf(clip.getDescription().getLabel()); }
        @Override void clearClip() { clip = null; }
    }
    Worker worker;
    @Before public void setup() throws Exception { DisplayRoute.displays.clear(); worker = new Worker(RuntimeEnvironment.getApplication()); }
    @After public void teardown() {
        worker.dm.unregisterDisplayListener(worker.geometryListener);
        worker.work.removeCallbacksAndMessages(null); worker.work.getLooper().quit();
    }
    private JSONObject command(String cmd) throws Exception { return new JSONObject().put("cmd", cmd); }
    private JSONObject manual(String action) throws Exception {
        VDriveWorker.Session session = worker.new Session("com.tencent.mm");
        session.displayId = 7; worker.sessions.put(session.pkg, session); worker.load(session);
        return new JSONObject().put("cmd", "preview_input").put("action", action).put("expectedGeometry", worker.geometry(7).json());
    }

    @Test public void anAppWithoutNodesStillGetsTheTextAndTheUsersClipboardComesBack() throws Exception {
        JSONObject result = worker.text(command("text").put("text", "晚上七点见"));
        assertTrue(result.toString(), result.getBoolean("ok"));
        assertEquals("paste", result.getString("via")); assertFalse(result.getBoolean("verified"));
        assertEquals(Arrays.asList("Ctrl+A", "PASTE"), worker.keys);
        assertEquals("晚上七点见", worker.pasted);
        assertEquals("快递单号 123", worker.clip.getItemAt(0).getText().toString());
        assertTrue(worker.clip.getDescription().getExtras().getBoolean("com.android.systemui.SUPPRESS_CLIPBOARD_OVERLAY"));
        for (int display : DisplayRoute.displays) assertEquals(7, display);
    }
    @Test public void aNamedFieldIsNeverReplacedByWhateverHasTheCursor() throws Exception {
        assertEquals("NO_EDITABLE", worker.text(command("text").put("text", "x").put("viewId", "search")).getString("code"));
        assertEquals("NO_EDITABLE", worker.text(command("text").put("text", "x").put("index", 0)).getString("code"));
        assertTrue(worker.keys.isEmpty());
    }
    @Test public void aStillScreenMeansNothingHadTheCursor() throws Exception {
        worker.moved = false;
        JSONObject result = worker.paste(command("paste").put("text", "你好"));
        assertEquals("NO_FOCUSED_EDITABLE", result.getString("code"));
        assertEquals("快递单号 123", worker.clip.getItemAt(0).getText().toString());
        worker.moved = null; // 没在采集画面：说不清，不能当成失败。
        assertTrue(worker.paste(command("paste").put("text", "你好")).getBoolean("ok"));
    }
    @Test public void somethingTheUserCopiedMeanwhileIsKeptAndAnUnreadableClipboardIsCleared() throws Exception {
        worker.copiesMeanwhile = true;
        worker.paste(command("paste").put("text", "你好"));
        assertEquals("用户刚复制的", worker.clip.getItemAt(0).getText().toString());
        worker.copiesMeanwhile = false; worker.readable = false;
        worker.paste(command("paste").put("text", "密码"));
        assertNull("写过的字不能留在剪贴板里", worker.clip);
    }
    @Test public void theMainScreenIsNeverPastedInto() throws Exception {
        assertEquals("NO_TASK_ON_DISPLAY", worker.paste(command("paste").put("text", "x").put("displayId", 0)).getString("code"));
        assertTrue(worker.keys.isEmpty());
    }
    @Test public void clearingUsesNoClipboard() throws Exception {
        assertTrue(worker.paste(command("paste").put("text", "").put("replace", true)).getBoolean("ok"));
        assertEquals(Arrays.asList("Ctrl+A", "DEL"), worker.keys);
        assertNull(worker.pasted);
        assertEquals("BAD_ARGUMENT", worker.paste(command("paste").put("text", "")).getString("code"));
    }
    @Test public void takingOverCanTypeDeleteAndPressEnterButNothingElse() throws Exception {
        assertTrue(worker.preview(manual("paste").put("text", "你好")).getBoolean("ok"));
        assertEquals("接管时是接着写，不清掉原来的字", Arrays.asList("PASTE"), worker.keys);
        worker.keys.clear();
        assertTrue(worker.preview(manual("key").put("code", KeyEvent.KEYCODE_DEL).put("count", 3)).getBoolean("ok"));
        assertTrue(worker.preview(manual("key").put("code", KeyEvent.KEYCODE_ENTER)).getBoolean("ok"));
        assertEquals(Arrays.asList("DEL", "DEL", "DEL", "ENTER"), worker.keys);
        assertEquals("BAD_ARGUMENT", worker.preview(manual("key").put("code", KeyEvent.KEYCODE_HOME)).getString("code"));
        assertEquals("BAD_ARGUMENT", worker.preview(manual("text").put("text", "x")).getString("code"));
    }
}
