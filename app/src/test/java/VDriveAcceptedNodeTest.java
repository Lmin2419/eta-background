import android.app.Application;
import android.content.Context;
import android.view.MotionEvent;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 36, application = Application.class)
public class VDriveAcceptedNodeTest {
    static class Observer extends VDriveInputReadinessTest.Worker {
        JSONObject response;
        Boolean moved;
        Observer(Context app) throws Exception { super(app); }
        @Override JSONObject proxyA11y(JSONObject request, int timeout) {
            if (!"tapnode".equals(request.optString("cmd"))) return super.proxyA11y(request, timeout);
            nodeClicks++;
            return response;
        }
        @Override Boolean frameMoved(int did, long holdMs, long waitMs) { return moved; }
    }
    private Observer worker;
    @Before public void setup() throws Exception {
        worker = new Observer(RuntimeEnvironment.getApplication());
    }
    @After public void cleanup() {
        for (MotionEvent event : worker.events) event.recycle();
        worker.dm.unregisterDisplayListener(worker.geometryListener);
        worker.work.removeCallbacksAndMessages(null);
        worker.work.getLooper().quit();
    }
    private JSONObject action(String command) throws Exception {
        return worker.handle(new JSONObject().put("cmd", command)
                .put("x", 240).put("y", 200));
    }
    private void accepted(String command) throws Exception {
        worker.response = new JSONObject().put("ok", true).put("editable", false)
                .put("changed", false).put("operationMayHaveRun", true);
        JSONObject result = action(command);
        assertEquals(1, worker.nodeClicks);
        assertEquals(0, worker.injectCalls);
        assertEquals("a11y", result.getString("via"));
        assertTrue(result.getBoolean("accepted"));
        assertFalse(result.getBoolean("verified"));
        assertTrue(result.getBoolean("operationMayHaveRun"));
        assertEquals("ACTION_OUTCOME_UNKNOWN", result.getString("code"));
    }
    @Test public void neverReplaysAcceptedTapWithoutTreeChange() throws Exception { accepted("tap"); }
    @Test public void neverReplaysAcceptedLongPressWithoutTreeChange() throws Exception { accepted("press"); }
    private void quiet(boolean editable, Boolean moved) throws Exception {
        worker.moved = moved;
        worker.response = new JSONObject().put("ok", true).put("editable", editable)
                .put("changed", false).put("operationMayHaveRun", true);
    }
    /** 2026111634 高德：路线面板接受无障碍点击却什么都不做，画面一动没动时要补一次真实触摸。 */
    @Test public void aControlThatSwallowsTheClickGetsARealTouch() throws Exception {
        for (String command : new String[] {"tap", "press"}) {
            worker.injectCalls = 0;
            quiet(false, false);
            assertEquals("a11y+inject", action(command).getString("via"));
            assertEquals(command, 2, worker.injectCalls);
        }
    }
    @Test public void aNewFrameMeansTheClickAlreadyWorked() throws Exception {
        quiet(false, true);
        assertEquals("a11y", action("tap").getString("via"));
        assertEquals(0, worker.injectCalls);
    }
    /** 2026122602 提速：应用证实过只认真实触摸以后，只有点之前画面就自己在动，才不管新画面直接补。 */
    private void provenTouchOnly(long lastFrameAgoMs) throws Exception {
        VDriveWorker.Session session = worker.new Session("com.example.map");
        session.displayId = 7;
        worker.sessions.put(session.pkg, session);
        worker.load(session);
        worker.touchOnly.add(session.pkg);
        VDriveWorker.Frame frame = worker.new Frame();
        frame.receivedAt = android.os.SystemClock.elapsedRealtime() - lastFrameAgoMs;
        worker.frames.put(7, frame);
        quiet(false, true);
    }
    @Test public void aMovingScreenInAProvenAppGetsTheTouchRightAway() throws Exception {
        provenTouchOnly(0);
        assertEquals("a11y+inject", action("tap").getString("via"));
        assertEquals(2, worker.injectCalls);
    }
    /** 点之前是静的，新画面就可能是这一下引起的：再补等于点两下。 */
    @Test public void aStillScreenThatMovesAfterTheClickIsNeverTappedTwice() throws Exception {
        provenTouchOnly(5_000);
        assertEquals("a11y", action("tap").getString("via"));
        assertEquals(0, worker.injectCalls);
    }
    @Test public void textFieldsNeverGetATouch() throws Exception {
        quiet(true, false);
        assertEquals("a11y", action("tap").getString("via"));
        assertEquals("a11y", action("tap").getString("via"));
        assertEquals(0, worker.injectCalls);
    }
    /** 画面一直在动、分不清有没有生效：不自己补；看过屏幕还要再点同一处，才换成真实触摸，而且只点这一下。 */
    @Test public void askingAgainAtTheSameSpotUsesARealTouchOnce() throws Exception {
        quiet(false, true);
        action("tap");
        assertEquals("inject", action("tap").getString("via"));
        assertEquals(2, worker.injectCalls);
        assertEquals(1, worker.nodeClicks);
        assertEquals("a11y", action("tap").getString("via"));
        assertEquals(2, worker.injectCalls);
    }
    @Test public void ambiguousObserverFailureDoesNotReplay() throws Exception {
        worker.response = new JSONObject().put("ok", false).put("operationMayHaveRun", true)
                .put("code", "ACTION_OUTCOME_UNKNOWN");
        assertFalse(action("tap").getBoolean("ok"));
        assertEquals(1, worker.nodeClicks);
        assertEquals(0, worker.injectCalls);
    }
    @Test public void missingReplyIsNotProofOfRejection() throws Exception {
        worker.response = null;
        JSONObject result = action("tap");
        assertFalse(result.getBoolean("ok"));
        assertEquals("ACTION_OUTCOME_UNKNOWN", result.getString("code"));
        assertTrue(result.getBoolean("operationMayHaveRun"));
        assertEquals(0, worker.injectCalls);
    }
    @Test public void progressGuardCannotFallThroughToInjection() throws Exception {
        worker.response = new JSONObject().put("ok", false).put("code", "NO_PROGRESS")
                .put("operationMayHaveRun", false);
        assertEquals("NO_PROGRESS", action("press").getString("code"));
        assertEquals(0, worker.injectCalls);
    }
    @Test public void explicitNoNodeStillAllowsSingleGesture() throws Exception {
        worker.response = new JSONObject().put("ok", false).put("code", "NO_NODE");
        assertEquals("inject", action("tap").getString("via"));
        assertEquals(2, worker.injectCalls);
    }
}
