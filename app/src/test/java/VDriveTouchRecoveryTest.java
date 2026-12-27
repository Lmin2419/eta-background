import android.app.Application;
import android.content.Context;
import android.view.InputEvent;
import android.view.MotionEvent;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;

/**
 * Android 15+ InputDispatcher checks every injected touch stream with an InputVerifier per
 * display, and all injectInputEvent callers share one device id. The fake verifier below
 * follows the AOSP input_verifier.rs rules the engine depends on: DOWN is rejected while a
 * finger is already down, CANCEL needs FLAG_CANCELED and a finger to cancel, UP needs one.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 36, application = Application.class, shadows = VDriveMotionFocusTest.DisplayAwareMotionEvent.class)
public class VDriveTouchRecoveryTest {
    static final int FLAG_CANCELED = 0x20;

    static final class Seen {
        final int action, flags, displayId;
        final long downTime;
        final boolean accepted;
        Seen(MotionEvent event, int displayId, boolean accepted) {
            action = event.getActionMasked();
            flags = event.getFlags();
            downTime = event.getDownTime();
            this.displayId = displayId;
            this.accepted = accepted;
        }
    }

    static class Worker extends VDriveWorker {
        final List<Seen> events = new ArrayList<>();
        final Map<Integer, Boolean> fingerDown = new HashMap<>();
        boolean rejectEverything;
        /** 接下来几次「按下」找不到窗口：系统照样记下手指按着，但不送达，补的取消也报失败。 */
        int downsWithoutWindow;
        private boolean delivered = true;

        Worker(Context context) throws Exception {
            super(context);
            work.removeCallbacksAndMessages(null);
            displayId = 7;
        }

        @Override void injectEvent(InputEvent event) throws Exception {
            MotionEvent motion = (MotionEvent) event;
            int did = ((Number) MotionEvent.class.getMethod("getDisplayId").invoke(motion)).intValue();
            boolean down = Boolean.TRUE.equals(fingerDown.get(did));
            boolean ok;
            switch (motion.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    ok = !down;
                    if (ok) {
                        fingerDown.put(did, true);
                        delivered = downsWithoutWindow == 0;
                        if (!delivered) { downsWithoutWindow--; ok = false; }
                    }
                    break;
                case MotionEvent.ACTION_MOVE: ok = down; break;
                case MotionEvent.ACTION_UP: ok = down; if (ok) fingerDown.put(did, false); break;
                case MotionEvent.ACTION_CANCEL:
                    ok = down && (motion.getFlags() & FLAG_CANCELED) != 0;
                    if (ok) {
                        fingerDown.put(did, false);
                        ok = delivered;
                        delivered = true;
                    }
                    break;
                default: ok = false;
            }
            if (rejectEverything) ok = false;
            events.add(new Seen(motion, did, ok));
            if (!ok) throw new IllegalStateException("INPUT_REJECTED: injectInputEvent did not accept MotionEvent");
        }

        @Override void sleepCancellable(long ms) throws Exception {
            checkCanceled();
            org.robolectric.shadows.ShadowSystemClock.advanceBy(java.time.Duration.ofMillis(ms));
        }

        @Override boolean hasTaskOnDisplay() { return true; }
        @Override DisplayGeometry geometry(int did) {
            return new DisplayGeometry(1080, 2376, 0, did, 420);
        }
    }

    private Worker worker;

    @Before public void setUp() throws Exception {
        worker = new Worker(RuntimeEnvironment.getApplication());
    }

    @After public void tearDown() {
        if (worker == null) return;
        worker.dm.unregisterDisplayListener(worker.geometryListener);
        worker.work.removeCallbacksAndMessages(null);
        worker.work.getLooper().quit();
    }

    private void assertSequence(int... actions) {
        assertEquals(actions.length, worker.events.size());
        for (int i = 0; i < actions.length; i++) {
            assertEquals("event " + i, actions[i], worker.events.get(i).action);
        }
    }

    @Test public void cancelCarriesFlagCanceledSoTheFingerIsReallyReleased() throws Exception {
        // BgPower's touch-wake: press and cancel at (1,1). Before e54 the CANCEL had no
        // FLAG_CANCELED, the verifier refused it and the finger stayed down on the display.
        long down = android.os.SystemClock.uptimeMillis();
        worker.injectMotion(7, down, MotionEvent.ACTION_DOWN, 1, 1);
        worker.injectMotion(7, down, MotionEvent.ACTION_CANCEL, 1, 1);
        assertNotEquals(0, worker.events.get(1).flags & FLAG_CANCELED);
        assertTrue(worker.events.get(1).accepted);

        worker.events.clear();
        worker.injectTouch(7, 300, 600, 300, 600, 0, 0);
        assertSequence(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP);
        assertTrue(worker.events.get(0).accepted);
    }

    @Test public void tapAfterAStaleTouchCancelsItAndPressesAgain() throws Exception {
        worker.fingerDown.put(7, true); // e.g. a killed `input swipe` or an old engine's bare CANCEL
        org.robolectric.shadows.ShadowSystemClock.advanceBy(java.time.Duration.ofMillis(5));
        worker.injectTouch(7, 300, 600, 300, 600, 0, 0);

        assertSequence(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_CANCEL,
                MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP);
        assertFalse(worker.events.get(0).accepted);
        assertTrue(worker.events.get(1).accepted);
        assertNotEquals(0, worker.events.get(1).flags & FLAG_CANCELED);
        assertTrue(worker.events.get(2).accepted);
        assertTrue(worker.events.get(3).accepted);
        // the retried press and its release form one gesture
        assertEquals(worker.events.get(2).downTime, worker.events.get(3).downTime);
        assertEquals(Boolean.FALSE, worker.fingerDown.get(7));
    }

    @Test public void swipeAfterAStaleTouchKeepsOneGestureTimeline() throws Exception {
        worker.fingerDown.put(7, true);
        worker.injectTouch(7, 100, 200, 300, 400, 0, 32);
        Seen retry = worker.events.get(2);
        assertEquals(MotionEvent.ACTION_DOWN, retry.action);
        for (int i = 3; i < worker.events.size(); i++) {
            assertTrue("event " + i, worker.events.get(i).accepted);
            assertEquals(retry.downTime, worker.events.get(i).downTime);
        }
        assertEquals(MotionEvent.ACTION_UP, worker.events.get(worker.events.size() - 1).action);
        assertEquals(Boolean.FALSE, worker.fingerDown.get(7));
    }

    @Test public void staleTouchOnAnotherDisplayDoesNotAffectThisOne() throws Exception {
        worker.fingerDown.put(0, true);
        worker.injectTouch(7, 300, 600, 300, 600, 0, 0);
        assertSequence(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP);
        assertEquals(Boolean.TRUE, worker.fingerDown.get(0));
    }

    @Test public void rejectionWithNothingToCancelStillFailsWithoutRetryLoop() throws Exception {
        worker.rejectEverything = true;
        try {
            worker.injectTouch(7, 300, 600, 300, 600, 0, 0);
            fail("Expected INPUT_REJECTED");
        } catch (IllegalStateException expected) {
            assertTrue(expected.getMessage().startsWith("INPUT_REJECTED"));
        }
        // press, clear, press once more, clear again. No further retry and no UP for a finger never down.
        assertSequence(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_CANCEL,
                MotionEvent.ACTION_DOWN, MotionEvent.ACTION_CANCEL);
    }

    /** 模拟器安卓 16、17 上的真实顺序：唤醒时的按下没有窗口接，之后第一次滑动被当成重复按下。 */
    @Test public void swipeWorksAfterAPressThatFoundNoWindow() throws Exception {
        worker.downsWithoutWindow = 1;
        try {
            worker.injectMotion(7, 1, MotionEvent.ACTION_DOWN, 1, 1);
            fail("Expected INPUT_REJECTED");
        } catch (IllegalStateException expected) { }
        assertEquals(Boolean.TRUE, worker.fingerDown.get(7));
        worker.events.clear();

        worker.injectTouch(7, 100, 600, 100, 300, 0, 32);
        assertFalse(worker.events.get(0).accepted);
        assertFalse("nothing to deliver the cancel to", worker.events.get(1).accepted);
        Seen press = worker.events.get(2);
        assertEquals(MotionEvent.ACTION_DOWN, press.action);
        for (int i = 2; i < worker.events.size(); i++) {
            assertTrue("event " + i, worker.events.get(i).accepted);
            assertEquals(press.downTime, worker.events.get(i).downTime);
        }
        assertEquals(MotionEvent.ACTION_UP, worker.events.get(worker.events.size() - 1).action);
        assertEquals(Boolean.FALSE, worker.fingerDown.get(7));
    }

    @Test public void aPressThatNeverFindsAWindowLeavesNoFingerBehind() throws Exception {
        worker.downsWithoutWindow = 2;
        try {
            worker.injectTouch(7, 300, 600, 300, 600, 0, 0);
            fail("Expected INPUT_REJECTED");
        } catch (IllegalStateException expected) { }
        assertEquals(Boolean.FALSE, worker.fingerDown.get(7));
        worker.events.clear();
        worker.injectTouch(7, 300, 600, 300, 600, 0, 0);
        assertSequence(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP);
    }
}
