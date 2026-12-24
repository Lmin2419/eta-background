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
        Observer(Context app) throws Exception { super(app); }
        @Override JSONObject proxyA11y(JSONObject request, int timeout) {
            if (!"tapnode".equals(request.optString("cmd"))) return super.proxyA11y(request, timeout);
            nodeClicks++;
            return response;
        }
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
