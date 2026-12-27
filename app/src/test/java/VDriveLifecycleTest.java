import android.app.Application;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.PixelFormat;
import android.hardware.display.DisplayManager;
import android.hardware.display.VirtualDisplay;
import android.media.ImageReader;
import android.os.Handler;
import android.view.Surface;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.Implementation;
import org.robolectric.annotation.Implements;
import org.robolectric.shadows.ShadowDisplayManager;
import org.robolectric.shadows.ShadowProcess;
import static org.junit.Assert.*;

/** Resource rollback and handoff acknowledgement regressions. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 36, application = Application.class)
public class VDriveLifecycleTest {
    private Worker worker;

    static class Worker extends VDriveWorker {
        boolean windowReady;
        int readinessCalls;
        boolean failDetach;
        int detaches;
        JSONObject windowProbe;
        boolean realHandover;
        boolean realPatrol;
        java.util.List<?> tasks;
        int taskDisplay = 42, moves, previewHints;
        Worker(Context context) throws Exception {
            super(context);
            work.removeCallbacksAndMessages(null);
        }
        @Override String focusedComponent() { return ""; }
        @Override DisplayGeometry geometry(int display) {
            return new DisplayGeometry(1080, 2376, 0, display, 420);
        }
        @Override JSONObject handover(JSONObject request) throws Exception {
            if (realHandover) return super.handover(request);
            return new JSONObject().put("ok", true).put("moved", true)
                .put("taskId", 71).put("toDisplay", 0);
        }
        @Override String foregroundWindowSnapshot(String pkg, int display) {
            readinessCalls++;
            return windowProbe == null ? (windowReady ? "stable-window" : null) : super.foregroundWindowSnapshot(pkg, display);
        }
        @Override JSONObject proxyA11y(JSONObject request, int timeout) {
            if ("preview_hint".equals(request.optString("cmd"))) previewHints++;
            return windowProbe;
        }
        @Override int displayOfTask(int task) { return taskDisplay; }
        @Override boolean waitForTaskDisplay(int task, int display, int attempts) { return taskDisplay == display; }
        @Override void moveTask(int task, int display) { moves++; taskDisplay = display; }
        @Override void tickSession(Session session, long now) { if (realPatrol) super.tickSession(session, now); }
        @Override java.util.List<?> rootTasksSnapshot() { return tasks; }
        @Override void sleepCancellable(long ms) { org.robolectric.shadows.ShadowSystemClock.advanceBy(java.time.Duration.ofMillis(ms)); }
        @Override void detachCaptureSurface(Session session) {
            detaches++;
            if (failDetach) throw new IllegalStateException("audit: detach rejected");
            super.detachCaptureSurface(session);
        }
    }

    @Implements(DisplayManager.class)
    public static class RejectDisplayCreation extends ShadowDisplayManager {
        @Implementation
        protected VirtualDisplay createVirtualDisplay(String name, int width, int height,
                int density, Surface surface, int flags, VirtualDisplay.Callback callback, Handler handler) {
            throw new IllegalStateException("audit: virtual display creation rejected");
        }
    }

    @Implements(DisplayManager.class)
    public static class RejectDisplayPackage extends ShadowDisplayManager {
        String reason = "packageName must match the calling uid";
        @Implementation
        protected VirtualDisplay createVirtualDisplay(String name, int width, int height,
                int density, Surface surface, int flags, VirtualDisplay.Callback callback, Handler handler) {
            throw new SecurityException(reason);
        }
    }

    @After public void cleanUpFixture() {
        if (worker == null) return;
        for (VDriveWorker.Frame frame : worker.frames.values()) frame.close();
        worker.frames.clear();
        if (worker.reader != null) worker.reader.close();
        worker.dm.unregisterDisplayListener(worker.geometryListener);
        worker.work.removeCallbacksAndMessages(null);
        worker.work.getLooper().quit();
    }

    @Test @Config(shadows = RejectDisplayCreation.class)
    public void failedDisplayCreationMustReleasePreparedCapture() throws Exception {
        worker = new Worker(RuntimeEnvironment.getApplication());
        try {
            worker.create(new JSONObject().put("width", 32).put("height", 64).put("density", 160));
            fail("Fault injection did not run");
        } catch (IllegalStateException expected) {
            assertEquals("audit: virtual display creation rejected", expected.getMessage());
        }
        assertNull("Failed creation left an ImageReader attached to the worker", worker.reader);
    }

    @Test @Config(sdk = 30, shadows = RejectDisplayPackage.class)
    public void android11RootPackageRejectionReportsWhyAndReleasesCapture() throws Exception {
        worker = new Worker(RuntimeEnvironment.getApplication());
        JSONObject request = new JSONObject().put("width", 32).put("height", 64).put("density", 160);
        ShadowProcess.setUid(0);
        JSONObject result = worker.create(request);
        assertFalse(result.getBoolean("ok"));
        assertEquals("ROOT_DISPLAY_PACKAGE_UNSUPPORTED", result.getString("code"));
        assertTrue(result.getString("error").contains("Root"));
        assertNull(worker.reader);
        assertNull(worker.vd);
        assertTrue(worker.frames.isEmpty());

        ShadowProcess.setUid(2000);
        assertThrows(SecurityException.class, () -> worker.create(request));
        ShadowProcess.setUid(0);
        RejectDisplayPackage manager = org.robolectric.shadow.api.Shadow.extract(worker.dm);
        manager.reason = "Requires CAPTURE_VIDEO_OUTPUT permission";
        assertThrows(SecurityException.class, () -> worker.create(request));
        assertNull(worker.reader);
    }

    @Test @Config(shadows = RejectDisplayPackage.class)
    public void newerRootDisplayDenialIsNotMappedToAndroid11() throws Exception {
        worker = new Worker(RuntimeEnvironment.getApplication());
        ShadowProcess.setUid(0);
        assertThrows(SecurityException.class, () -> worker.create(
                new JSONObject().put("width", 32).put("height", 64).put("density", 160)));
        assertNull(worker.reader);
    }

    @Test public void unreadyFrontWindowMustNotBeReportedAsCompletedHandoff() throws Exception {
        worker = new Worker(RuntimeEnvironment.getApplication());
        VDriveWorker.Session session = worker.new Session("audit.target");
        session.orphanAt = 1;
        session.displayId = 42;
        session.taskId = 71;
        worker.sessions.put(session.pkg, session);
        worker.load(session);
        JSONObject result = worker.presentCompleted(new JSONObject());
        assertFalse(result.getBoolean("windowReady"));
        assertFalse("Moved task without a ready front window still returned ok=true", result.getBoolean("ok"));
    }

    @Test public void normalFinishReleasesCaptureWhilePreservingSessionIdentity() throws Exception {
        worker = new Worker(RuntimeEnvironment.getApplication());
        VDriveWorker.Session session = worker.new Session("audit.target");
        session.displayId = 42;
        session.taskId = 71;
        session.reader = ImageReader.newInstance(32, 64, PixelFormat.RGBA_8888, 3);
        worker.sessions.put(session.pkg, session);
        worker.load(session);
        VDriveWorker.Frame frame = worker.new Frame();
        Bitmap bitmap = Bitmap.createBitmap(32, 64, Bitmap.Config.ARGB_8888);
        frame.bmp = bitmap;
        worker.frames.put(42, frame);
        JSONObject result = worker.finish(new JSONObject().put("mode", "notify"));
        assertTrue(result.getBoolean("ok"));
        assertNull(worker.reader);
        assertNull(session.reader);
        assertTrue(bitmap.isRecycled());
        assertTrue(worker.frames.isEmpty());
        assertSame(session, worker.sessions.get("audit.target"));
    }

    @Test public void successfulHandoffWaitsForAStableDestinationInsteadOfTwoImmediateProbes() throws Exception {
        worker = new Worker(RuntimeEnvironment.getApplication());
        worker.windowReady = true;
        VDriveWorker.Session session = worker.new Session("audit.target");
        session.orphanAt = 1;
        session.displayId = 42;
        session.taskId = 71;
        worker.sessions.put(session.pkg, session);
        worker.load(session);
        JSONObject result = worker.presentCompleted(new JSONObject());
        assertTrue(result.getBoolean("ok"));
        assertTrue(result.getBoolean("windowReady"));
        assertEquals(5, worker.readinessCalls); // 0/100/200/300/400 ms, not just two ready reads.
    }

    @Test public void failedDetachKeepsCaptureUsableAndDoesNotAcknowledgeParking() throws Exception {
        worker = new Worker(RuntimeEnvironment.getApplication());
        VDriveWorker.Session session = worker.new Session("audit.target");
        session.displayId = 42;
        session.reader = ImageReader.newInstance(32, 64, PixelFormat.RGBA_8888, 3);
        session.vd = worker.dm.createVirtualDisplay("failed-park", 32, 64, 160, session.reader.getSurface(), 0);
        session.displayId = session.vd.getDisplay().getDisplayId();
        worker.sessions.put(session.pkg, session);
        worker.load(session);
        worker.failDetach = true;
        try { worker.finish(new JSONObject().put("mode", "notify")); fail("detach must fail"); }
        catch (IllegalStateException expected) { assertEquals("audit: detach rejected", expected.getMessage()); }
        assertNotNull(worker.reader);
        assertSame(worker.reader, session.reader);
        assertEquals(0, session.orphanAt);
        assertFalse(worker.isParked());
        worker.failDetach = false;
        assertTrue(worker.finish(new JSONObject().put("mode", "notify")).getBoolean("parked"));
        assertNull(worker.reader);
    }

    @Test public void focusedWindowAlsoNeedsVisibleApplicationBoundsOnTheTargetDisplay() throws Exception {
        worker = new Worker(RuntimeEnvironment.getApplication());
        JSONObject window = new JSONObject().put("id", 7).put("package", "audit.target").put("type", 1)
                .put("focused", true).put("visible", true).put("bounds", new org.json.JSONArray("[0,0,1080,2300]"));
        worker.windowProbe = new JSONObject().put("ok", true).put("displayId", 0)
                .put("windows", new org.json.JSONArray().put(window));
        assertNotNull(worker.foregroundWindowSnapshot("audit.target", 0));
        window.put("visible", false);
        assertNull(worker.foregroundWindowSnapshot("audit.target", 0));
        window.put("visible", true).put("bounds", new org.json.JSONArray("[0,0,0,0]"));
        assertNull(worker.foregroundWindowSnapshot("audit.target", 0));
        window.put("bounds", new org.json.JSONArray("[2000,0,3000,2300]"));
        assertNull(worker.foregroundWindowSnapshot("audit.target", 0));
        window.put("bounds", new org.json.JSONArray("[0,0,1080,2300]")).put("type", 3);
        assertNull(worker.foregroundWindowSnapshot("audit.target", 0));
        window.put("type", 1);
        worker.windowProbe.put("displayId", 42);
        assertNull(worker.foregroundWindowSnapshot("audit.target", 0));
    }

    @Test public void repeatingHandoffObservesMovedTaskWithoutAnotherMove() throws Exception {
        worker = new Worker(RuntimeEnvironment.getApplication());
        worker.realHandover = true;
        VDriveWorker.Session session = worker.new Session("audit.target");
        session.orphanAt = 1; session.displayId = 42; session.taskId = 71;
        worker.sessions.put(session.pkg, session);
        worker.load(session);
        JSONObject request = new JSONObject().put("package", session.pkg).put("toDisplay", 0);
        assertTrue(worker.handover(request).getBoolean("ok"));
        assertEquals(1, worker.moves);
        assertEquals(71, session.taskId);
        assertTrue(worker.handover(request).getBoolean("ok"));
        assertEquals(1, worker.moves);
    }

    @Test public void activeTaskMovedByUserBlocksInputAndCannotBePulledBackByReuse() throws Exception {
        worker = new Worker(RuntimeEnvironment.getApplication());
        VDriveWorker.Session session = worker.new Session("audit.target");
        session.displayId = 42; session.taskId = 71;
        worker.sessions.put(session.pkg, session); worker.load(session);
        worker.taskDisplay = 0;
        assertEquals("APP_TAKEN_OVER", worker.foregroundGuard().getString("code"));
        assertTrue(worker.isTakenOver()); assertTrue(worker.isHandingOver());
        assertEquals("APP_TAKEN_OVER", worker.handle(new JSONObject().put("cmd", "tap")).getString("code"));
        assertEquals("APP_TAKEN_OVER", worker.reuseSession(session, "audit.target/.Main").getString("code"));
        assertEquals(0, worker.moves);
    }

    @Test public void recentsVisibilityOrUnknownPlacementDoesNotProveTaskMoved() throws Exception {
        worker = new Worker(RuntimeEnvironment.getApplication());
        VDriveWorker.Session session = worker.new Session("audit.target");
        session.displayId = 42; session.taskId = 71;
        worker.sessions.put(session.pkg, session); worker.load(session);
        assertNull(worker.foregroundGuard());
        worker.taskDisplay = -1;
        assertNull(worker.foregroundGuard());
        assertFalse(worker.isTakenOver());
        // Completed pages may be deliberately reopened by a new user-authorized run.
        worker.taskDisplay = 0; session.orphanAt = 1; worker.load(session);
        assertNull(worker.foregroundGuard());
        assertFalse(worker.isHandingOver());
        worker.prepareRelease();
        assertTrue(worker.isHandingOver());
        assertFalse(worker.isTakenOver());
    }
    @Test public void closingPreviewDropsParkedCaptureWithoutChangingAiFrameOrTaskIdentity() throws Exception {
        worker = new Worker(RuntimeEnvironment.getApplication());
        VDriveWorker.Session session = worker.new Session("audit.preview");
        session.displayId = 42; session.taskId = 71; session.orphanAt = 1;
        session.reader = ImageReader.newInstance(32, 64, PixelFormat.RGBA_8888, 3);
        worker.sessions.put(session.pkg, session); worker.load(session);
        VDriveWorker.Frame frame = worker.new Frame();
        Bitmap bitmap = Bitmap.createBitmap(32, 64, Bitmap.Config.ARGB_8888);
        frame.bmp = bitmap; worker.frames.put(42, frame);
        JSONObject aiFrame = new JSONObject().put("frameId", "model-original");
        worker.lastScreenshot = aiFrame;
        assertTrue(worker.preview(new JSONObject().put("cmd", "preview_release")).getBoolean("ok"));
        assertNull(session.reader); assertTrue(bitmap.isRecycled()); assertTrue(worker.frames.isEmpty());
        assertSame(session, worker.sessions.get(session.pkg)); assertEquals(1, session.orphanAt);
        assertSame(aiFrame, worker.lastScreenshot);
    }
    @Test public void closingLivePreviewDoesNotDestroyTheAgentsCaptureSurface() throws Exception {
        worker = new Worker(RuntimeEnvironment.getApplication());
        VDriveWorker.Session session = worker.new Session("audit.preview");
        session.displayId = 42; session.taskId = 71;
        session.reader = ImageReader.newInstance(32, 64, PixelFormat.RGBA_8888, 3);
        worker.sessions.put(session.pkg, session); worker.load(session);
        ImageReader capture = session.reader;
        assertTrue(worker.preview(new JSONObject().put("cmd", "preview_release")).getBoolean("ok"));
        assertSame(capture, session.reader); assertSame(capture, worker.reader);
    }

    @Test public void finishingAfterUserMovesAppCannotDetachTheSurfaceBeforeTheWindowIsReady() throws Exception {
        worker = new Worker(RuntimeEnvironment.getApplication());
        VDriveWorker.Session session = worker.new Session("audit.moved");
        session.displayId = 42; session.taskId = 71;
        session.reader = ImageReader.newInstance(32, 64, PixelFormat.RGBA_8888, 3);
        worker.sessions.put(session.pkg, session); worker.load(session);
        worker.taskDisplay = 0;
        assertEquals("APP_TAKEN_OVER", worker.finish(new JSONObject().put("mode", "notify")).getString("code"));
        assertNotNull(session.reader); assertEquals(0, session.orphanAt); assertFalse(worker.isParked());
        // Even a delayed preview close after a park must not bypass transition cleanup.
        session.orphanAt = 1; worker.load(session);
        assertTrue(worker.preview(new JSONObject().put("cmd", "preview_release")).getBoolean("ok"));
        assertNotNull(session.reader);
    }

    public static class RootTask {
        public int taskId = 71;
        public int displayId = 0;
    }

    public static class PreviewTask extends RootTask {
        public String baseActivity = "audit.preview";
        PreviewTask() { displayId = 42; }
    }

    public static class MainTask extends RootTask {
        public boolean visible = true;
        public int topActivityType = 2;
        MainTask() { taskId = 5; }
    }

    @Test public void restartAttemptCanOfferDirectionsButNeverMoveAnApp() throws Exception {
        worker = new Worker(RuntimeEnvironment.getApplication());
        VDriveWorker.Session session = worker.new Session("audit.preview");
        session.displayId = 42; session.taskId = 71;
        worker.sessions.put(session.pkg, session); worker.load(session);
        MainTask home = new MainTask();
        worker.tasks = java.util.Arrays.asList(new PreviewTask(), home);
        worker.windowProbe = new JSONObject().put("ok", true);
        worker.sleepCancellable(6000);
        worker.handleRestartAttempt(71, 42, true, false, false, true);
        worker.handleRestartAttempt(71, 42, false, false, true, true);
        worker.handleRestartAttempt(71, 42, false, false, false, false);
        worker.handleRestartAttempt(72, 42, false, false, false, true);
        worker.handleRestartAttempt(71, 43, false, false, false, true);
        home.topActivityType = 1;
        worker.handleRestartAttempt(71, 42, false, false, false, true);
        home.topActivityType = 2;
        home.visible = false;
        worker.handleRestartAttempt(71, 42, false, false, false, true);
        assertEquals(0, worker.previewHints);
        home.visible = true;
        worker.handleRestartAttempt(71, 42, false, false, false, true);
        worker.handleRestartAttempt(71, 42, false, false, false, true);
        assertEquals(1, worker.previewHints);
        assertEquals(0, worker.moves);
        assertFalse(worker.isTakenOver());
    }

    @Test public void previewMovesOnlyItsOwnSingleTaskFromTheObservedDisplayOnce() throws Exception {
        worker = new Worker(RuntimeEnvironment.getApplication());
        VDriveWorker.Session session = worker.new Session("audit.preview");
        session.displayId = 42; session.taskId = 71;
        worker.sessions.put(session.pkg, session); worker.load(session);
        PreviewTask root = new PreviewTask();
        JSONObject request = new JSONObject().put("cmd", "preview_foreground")
            .put("taskId", 71).put("package", session.pkg)
            .put("expectedGeometry", worker.geometry(42).json());
        worker.tasks = java.util.Arrays.asList(root, new PreviewTask());
        assertFalse(worker.preview(request).getBoolean("ok"));
        worker.tasks = java.util.Collections.singletonList(root);
        root.baseActivity = "audit.other";
        assertFalse(worker.preview(request).getBoolean("ok"));
        root.baseActivity = session.pkg;
        assertFalse(worker.preview(request.put("taskId", 72)).getBoolean("ok"));
        request.put("taskId", 71).put("expectedGeometry", worker.geometry(41).json());
        assertFalse(worker.preview(request).getBoolean("ok"));
        request.getJSONObject("expectedGeometry").remove("displayId");
        assertFalse(worker.preview(request).getBoolean("ok"));
        assertEquals(0, worker.moves);
        request.put("expectedGeometry", worker.geometry(42).json());
        JSONObject result = worker.preview(request);
        assertTrue(result.toString(), result.getBoolean("ok"));
        assertEquals(71, result.getInt("taskId"));
        assertEquals(0, result.getInt("toDisplay"));
        assertTrue(worker.isTakenOver());
        assertFalse(worker.preview(request).getBoolean("ok"));
        assertEquals(1, worker.moves);
    }

    @Test public void recentsHandoffKeepsSurfaceUntilTheDestinationWindowIsActuallyReady() throws Exception {
        worker = new Worker(RuntimeEnvironment.getApplication());
        worker.realPatrol = true;
        worker.tasks = java.util.Collections.singletonList(new RootTask());
        VDriveWorker.Session session = worker.new Session("audit.transition");
        session.reader = ImageReader.newInstance(32, 64, PixelFormat.RGBA_8888, 3);
        session.vd = worker.dm.createVirtualDisplay("transition", 32, 64, 160, session.reader.getSurface(), 0);
        session.displayId = session.vd.getDisplay().getDisplayId(); session.taskId = 71;
        worker.sessions.put(session.pkg, session); worker.load(session);
        worker.tickSession(session, 1000);
        assertTrue(worker.isTakenOver());
        assertNotNull("Surface must survive the first unready destination window", session.reader);
        worker.windowReady = true;
        worker.tickSession(session, 1200);
        assertNotNull("One ready probe is not sufficient", session.reader);
        worker.tickSession(session, 1400);
        assertNotNull("Two probes during the animation must not trigger release", session.reader);
        worker.tickSession(session, 1600);
        assertNull(session.reader);
        assertNull(session.vd);
        assertFalse(worker.sessions.containsKey(session.pkg));
        assertEquals(0, worker.moves); // Recents already moved it; never move/relaunch it again.
    }

    /** 2026111625: the user switched the app to the front and then left it before its window settled. */
    @Test public void handoffFinishesWhenTheUserLeftTheAppBeforeItsWindowSettled() throws Exception {
        worker = new Worker(RuntimeEnvironment.getApplication());
        worker.realPatrol = true;
        worker.tasks = java.util.Collections.singletonList(new RootTask());
        VDriveWorker.Session session = worker.new Session("audit.left");
        session.reader = ImageReader.newInstance(32, 64, PixelFormat.RGBA_8888, 3);
        session.vd = worker.dm.createVirtualDisplay("left", 32, 64, 160, session.reader.getSurface(), 0);
        session.displayId = session.vd.getDisplay().getDisplayId(); session.taskId = 71;
        worker.sessions.put(session.pkg, session); worker.load(session);
        worker.windowReady = false; // the app is no longer the focused window anywhere
        worker.tickSession(session, 1000);
        assertTrue(worker.isTakenOver());
        worker.tickSession(session, 3000);
        assertNotNull("Within the give-up window the surface is still kept", session.reader);
        worker.tickSession(session, 1000 + VDriveWorker.HANDOFF_GIVE_UP_MS);
        assertNull(session.reader);
        assertNull(session.vd);
        assertFalse(worker.sessions.containsKey(session.pkg));
        assertEquals(0, worker.moves); // never moved or relaunched by the engine
    }

    @Test public void readyWindowIdentityOrBoundsChangesRestartTheHandoffQuietInterval() throws Exception {
        worker = new Worker(RuntimeEnvironment.getApplication()); worker.realPatrol = true;
        worker.tasks = java.util.Collections.singletonList(new RootTask());
        VDriveWorker.Session session = worker.new Session("audit.transition");
        session.reader = ImageReader.newInstance(32, 64, PixelFormat.RGBA_8888, 3);
        session.vd = worker.dm.createVirtualDisplay("layout-transition", 32, 64, 160, session.reader.getSurface(), 0);
        session.displayId = session.vd.getDisplay().getDisplayId(); session.taskId = 71;
        worker.sessions.put(session.pkg, session); worker.load(session);
        JSONObject window = new JSONObject().put("id", 7).put("package", session.pkg).put("type", 1)
                .put("focused", true).put("visible", true).put("bounds", new org.json.JSONArray("[0,0,1080,2300]"));
        worker.windowProbe = new JSONObject().put("ok", true).put("displayId", 0)
                .put("windows", new org.json.JSONArray().put(window));
        worker.tickSession(session, 1000);
        window.put("id", 8); worker.tickSession(session, 1400);
        assertNotNull("A different ready window must not satisfy the old window's interval", session.reader);
        window.put("bounds", new org.json.JSONArray("[0,0,1080,2200]")); worker.tickSession(session, 1800);
        assertNotNull("Resized ready window is still transitioning", session.reader);
        worker.tickSession(session, 2199); assertNotNull(session.reader);
        worker.tickSession(session, 2200); assertNull(session.reader); assertNull(session.vd);
        assertEquals(0, worker.moves);
    }

    @Test public void finalDisplayReleaseDoesNotToggleItsSurfaceOffBeforeRemovingIt() throws Exception {
        worker = new Worker(RuntimeEnvironment.getApplication());
        VDriveWorker.Session session = worker.new Session("audit.final-release");
        session.reader = ImageReader.newInstance(32, 64, PixelFormat.RGBA_8888, 3);
        session.vd = worker.dm.createVirtualDisplay("release-once", 32, 64, 160, session.reader.getSurface(), 0);
        session.displayId = session.vd.getDisplay().getDisplayId(); session.taskId = 71;
        worker.sessions.put(session.pkg, session); worker.load(session);
        worker.failDetach = true;
        worker.releaseSessionFully(session, false);
        assertEquals("Final release must not first send a separate display-off transition", 0, worker.detaches);
        assertNull(session.vd); assertNull(session.reader); assertTrue(worker.frames.isEmpty());
        assertFalse(worker.sessions.containsKey(session.pkg));
        assertEquals(0, worker.moves);
    }

}
