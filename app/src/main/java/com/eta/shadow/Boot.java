package com.eta.shadow;

import android.accessibilityservice.AccessibilityService;
import android.content.Intent;
import io.github.mangi.eta.R;
import io.github.mangi.eta.agent.runtime.TaskPreviewRegistry;
import io.github.mangi.eta.ui.components.EtaToastCenter;
import android.graphics.Rect;
import android.os.Bundle;
import android.os.SystemClock;
import android.util.SparseArray;
import android.util.SparseLongArray;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityWindowInfo;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.PrintStream;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Accessibility observer living inside Eta's own accessibility service.
 *
 * Eta already runs AgentAccessibilityService; instead of shipping a second APK with its
 * own service, Boot rides on that one. It exposes the node-tree commands on 8738 so the
 * engine (or the built-in tools) can read the screen and write text.
 */
public final class Boot {
    static final int PORT = 8738;   // the original Eta build keeps its own listener on 8734

    private static volatile AccessibilityService service;
    private static ServerSocket server;
    // S3: 观察者连接是长连接（wait/idle 可占线程数分钟），不宜用固定小池（会饿死长等待）；
    // 改为对并发处理线程数设上限，过载时直接拒掉多余连接，挡住线程无上限增长。
    private static final java.util.concurrent.atomic.AtomicInteger ACTIVE =
            new java.util.concurrent.atomic.AtomicInteger(0);
    private static final int MAX_ACTIVE = 32;
    private static volatile long lastEventAt = SystemClock.elapsedRealtime();
    private static volatile int eventCount = 0;
    private static final SparseLongArray lastEventByDisplay = new SparseLongArray();
    private static final ActionEvidence.Tracker clickProgress = new ActionEvidence.Tracker();

    public static void init(AccessibilityService svc) {
        android.util.Log.i("EtaShadow", "Boot.init called, svc=" + svc);
        if (svc == null) return;
        service = svc;
        try {
            startServer();
        } catch (Throwable ignored) { }
        reportEngine();
        // 预热后台虚拟屏引擎：打进包里的 dex + su 自启，让第一条 screen_* 不用等。
        try { Engine.warm(svc); } catch (Throwable ignored) { }
        // Room may still be opening eta.db at this point, so drop the obsolete
        // switch row from a worker thread once the process has settled.
        new Thread(new Runnable() {
            public void run() {
                try { Thread.sleep(3000L); } catch (InterruptedException ignored) { }
                try { ShadowSettings.cleanupLegacyRow(service); } catch (Throwable ignored) { }
            }
        }).start();
        android.util.Log.i("EtaShadow", "server started, engine released");
    }

    /** Report the private staging directory; Engine verifies the running pair separately. */
    private static void reportEngine() {
        try {
            java.io.File dex = new java.io.File(service.getFilesDir(), "eta-engine-stage/vdrive.dex");
            java.io.File verFile = new java.io.File(service.getFilesDir(), "eta-engine-stage/vdrive.version");
            android.util.Log.i("EtaShadow", "engine on disk: "
                    + (dex.exists() ? dex.length() + "B" : "missing")
                    + " stamp=" + readText(verFile).trim());
        } catch (Throwable t) {
            android.util.Log.w("EtaShadow", "reportEngine failed: " + t);
        }
    }

    private static String readText(java.io.File f) {
        try (java.io.FileInputStream in = new java.io.FileInputStream(f)) {
            java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream();
            byte[] buf = new byte[1024];
            int n;
            while ((n = in.read(buf)) > 0) bo.write(buf, 0, n);
            return new String(bo.toByteArray(), "UTF-8");
        } catch (Throwable t) {
            return "";
        }
    }

    /** Called from the service's onAccessibilityEvent so waits can see UI changes. */
    private static volatile long lastRebindAt = 0;

    public static void onEvent(android.view.accessibility.AccessibilityEvent event) {
        eventCount++;
        long now = SystemClock.elapsedRealtime();
        lastEventAt = now;
        // The accept thread dies silently if the server socket breaks (force-stop of a
        // related process, fd exhaustion...). Events keep flowing, so this is the one
        // place that notices: rebind at most every 10s.
        if ((server == null || server.isClosed()) && now - lastRebindAt > 10_000) {
            lastRebindAt = now;
            startServer();
        }
        // 热路径（滚动时每秒上百次）：旧版每个事件都重新反射查找一次 getDisplayId，
        // 这里只查找一次并缓存 Method，行为不变。
        try {
            java.lang.reflect.Method m = displayIdMethod;
            if (m == null) {
                m = event.getClass().getMethod("getDisplayId");
                displayIdMethod = m;
            }
            int d = (Integer) m.invoke(event);
            synchronized (lastEventByDisplay) { lastEventByDisplay.put(d, now); }
            if (event.getEventType() == android.view.accessibility.AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
                CharSequence pkg = event.getPackageName();
                ShadowTools.onWindowChanged(d, pkg == null ? null : pkg.toString());
            }
        } catch (Throwable t) {
            if (!displayIdWarned) {
                displayIdWarned = true;
                android.util.Log.w("EtaShadow", "event displayId unavailable: " + t);
            }
        }
    }

    private static volatile java.lang.reflect.Method displayIdMethod;
    private static volatile boolean displayIdWarned;

    /** 无障碍服务解绑 / 销毁时调用：不再持有已失效的 service 引用。 */
    public static void detach(AccessibilityService svc) {
        if (svc != null && service == svc) service = null;
    }

    /** 观察者是否在本进程内正常服务（同进程，无需走端口探测）。 */
    static boolean serving() {
        ServerSocket s = server;
        return service != null && s != null && !s.isClosed();
    }

    private static synchronized void startServer() {
        if (server != null && !server.isClosed()) return;
        for (int attempt = 0; attempt < 3; attempt++) {
            if (startServerOnce()) return;
            try { Thread.sleep(300); } catch (InterruptedException ignored) { }
        }
    }

    private static synchronized boolean startServerOnce() {
        if (server != null && !server.isClosed()) return true;
        try {
            server = new ServerSocket();
            server.setReuseAddress(true);
            server.bind(new InetSocketAddress("127.0.0.1", PORT));
            Thread t = new Thread(new Runnable() {
                public void run() {
                    while (true) {
                        try {
                            final Socket s = server.accept();
                            if (ACTIVE.get() >= MAX_ACTIVE) {
                                try { s.close(); } catch (Throwable ignored) { }   // 过载保护
                                continue;
                            }
                            ACTIVE.incrementAndGet();
                            Thread c = new Thread(new Runnable() {
                                public void run() {
                                    try { serve(s); } finally { ACTIVE.decrementAndGet(); }
                                }
                            });
                            c.setDaemon(true);
                            c.start();
                        } catch (Throwable e) {
                            if (server.isClosed()) return;
                            try { Thread.sleep(200); } catch (InterruptedException ignored) { }
                        }
                    }
                }
            });
            t.setDaemon(true);
            t.start();
            return true;
        } catch (Throwable ignored) {
            try { if (server != null) server.close(); } catch (Throwable ignored2) { }
            server = null;
            return false;
        }
    }

    private static void serve(Socket sock) {
        try (Socket s = sock) {
            s.setSoTimeout(10000);
            BufferedReader r = new BufferedReader(new InputStreamReader(s.getInputStream(), "UTF-8"));
            String line = EngineWire.readLine(r, EngineWire.REQUEST_LIMIT);
            if (line == null) return;
            PrintStream w = new PrintStream(s.getOutputStream(), true, "UTF-8");
            while (line != null) {
                line = line.trim();
                if (line.isEmpty()) { line = EngineWire.readLine(r, EngineWire.REQUEST_LIMIT); continue; }
                JSONObject res;
                long t0 = SystemClock.elapsedRealtime();
                try {
                    JSONObject request = new JSONObject(line);
                    if (!EngineWire.authorized(request, EngineCredential.get(service))) {
                        w.println("RESULT:{\"ok\":false,\"code\":\"UNAUTHORIZED\"}");
                        return;
                    }
                    request.remove("auth");
                    res = handle(request);
                } catch (Throwable e) {
                    res = new JSONObject().put("ok", false)
                            .put("error", e.getClass().getSimpleName() + ": " + e.getMessage());
                }
                res.put("ms", SystemClock.elapsedRealtime() - t0);
                w.println("RESULT:" + res);
                line = EngineWire.readLine(r, EngineWire.REQUEST_LIMIT);
            }
        } catch (Throwable ignored) { }
    }

    interface RootQuery { JSONObject execute(JSONObject request) throws Exception; }
    static RootQuery rootQuery = Boot::queryRoot;

    private static JSONObject queryRoot(JSONObject request) throws Exception {
        try (Socket engine = new Socket()) {
            engine.connect(new java.net.InetSocketAddress("127.0.0.1", 8733), 1000);
            engine.setSoTimeout(2000);
            java.io.PrintStream out = new java.io.PrintStream(engine.getOutputStream(), true, "UTF-8");
            out.println(new JSONObject(request.toString()).put("auth", EngineCredential.get(service)));
            String response = EngineWire.readLine(new java.io.BufferedReader(new java.io.InputStreamReader(engine.getInputStream(), "UTF-8")), EngineWire.RESPONSE_LIMIT);
            if (response == null) throw new java.io.IOException("Root closed geometry query");
            return new JSONObject(response.replaceFirst("^RESULT:", ""));
        }
    }

    private static JSONObject geometryState(JSONObject req) throws Exception {
        return geometryState(req, null);
    }

    private static JSONObject geometryState(JSONObject req, JSONObject observedGeometry) throws Exception {
        int did = req.optInt("displayId", 0);
        if (req.has("sessionId")) {
            // Accessibility can see private-display windows even when the App's
            // DisplayManager cannot see that Root-owned display. Root is authoritative.
            try {
                return rootQuery.execute(new JSONObject().put("cmd", "validate")
                        .put("sessionId", req.optString("sessionId")).put("displayId", did)
                        .put("action", req.optString("cmd")).put("observed", observedGeometry != null)
                        .put("expectedGeometry", observedGeometry));
            } catch (Exception unavailable) {
                return new JSONObject().put("ok", false).put("code", "SESSION_UNAVAILABLE")
                        .put("reason", "ROOT_GEOMETRY_UNAVAILABLE").put("displayId", did);
            }
        }
        // Root-to-observer callbacks carry a snapshot; querying the worker synchronously
        // here would deadlock. Root compares again when the callback returns.
        JSONObject geometry = req.optJSONObject("engineGeometry");
        if (geometry == null || geometry.optInt("displayId", -1) != did) geometry = displayGeometry(did);
        JSONObject invalid = ScreenGeometry.check(null, geometry);
        return invalid != null ? invalid : new JSONObject().put("ok", true).put("geometry", geometry);
    }

    private static JSONObject handle(JSONObject req) throws Exception {
        if (service == null) return new JSONObject().put("ok", false).put("code", "SERVICE_NOT_READY");
        String command = req.optString("cmd");
        if ("ping".equals(command) || "notify".equals(command)) return dispatch(req);
        JSONObject before = geometryState(req);
        if (!before.optBoolean("ok")) return before;
        JSONObject geometry = before.optJSONObject("geometry");
        JSONObject invalid = ScreenGeometry.check(req.optJSONObject("expectedGeometry"), geometry);
        if (invalid != null) return invalid.put("windows", windowGeometry(req.optInt("displayId", 0)));
        boolean clickAction = "click2".equals(command) || "tapnode".equals(command);
        JSONObject observation = clickAction ? BackgroundObservation.scene(windowsOf(req.optInt("displayId", 0)), req) : null;
        // Coordinate taps are guarded by their owning engine worker. Direct node clicks
        // bypass that worker, so keep their retry budget scoped to the runtime binding.
        String clickKey = null;
        if ("click2".equals(command)) {
            JSONObject selector = new JSONObject();
            for (String field : new String[]{"viewId", "text", "desc", "index", "exact"}) {
                if (req.has(field)) selector.put(field, req.get(field));
            }
            clickKey = req.optString("sessionId") + ":" + req.optInt("displayId") + ":"
                    + BackgroundObservation.digest(selector.toString()) + ":" + observation.optString("targetKey");
            JSONObject blocked = clickProgress.blocked(clickKey, observation, SystemClock.elapsedRealtime());
            if (blocked != null) return blocked;
        }
        JSONObject result = dispatch(req);
        JSONObject after = geometryState(req, result.optBoolean("ok") &&
                ("dump".equals(command) || "list".equals(command)) ? geometry : null);
        boolean mutating = "click2".equals(command) || "tapnode".equals(command) || "settext".equals(command) || "scroll".equals(command);
        if (!after.optBoolean("ok")) return after.put("operationMayHaveRun", mutating);
        JSONObject actual = after.optJSONObject("geometry");
        if (!ScreenGeometry.same(geometry, actual)) return ScreenGeometry.reject(
                "GEOMETRY_CHANGED_DURING_OPERATION", "GEOMETRY_CHANGED_DURING_OPERATION", geometry, actual)
                .put("operationMayHaveRun", mutating).put("windows", windowGeometry(req.optInt("displayId", 0)));
        if (clickAction) {
            JSONObject observedAfter = BackgroundObservation.scene(windowsOf(req.optInt("displayId", 0)), req);
            if (clickKey != null) clickProgress.record(clickKey, observation, observedAfter, result.optBoolean("ok"), SystemClock.elapsedRealtime());
            ActionEvidence.attach(result, observation, observedAfter);
            result.put("changed", result.optBoolean("verified"));
        } else if ("settext".equals(command)) {
            boolean accepted = result.optBoolean("ok"), verified = result.optBoolean("verified");
            result.put("accepted", accepted).put("outcome", !accepted ? "REJECTED" : verified ? "VERIFIED" : "UNKNOWN");
            if (accepted && !verified) result.put("code", "ACTION_OUTCOME_UNKNOWN").put("operationMayHaveRun", true);
        }
        return result.put("geometry", actual);
    }

    private static JSONObject displayGeometry(int did) throws Exception {
        android.hardware.display.DisplayManager manager = service.getSystemService(android.hardware.display.DisplayManager.class);
        android.view.Display display = manager.getDisplay(did < 0 ? 0 : did);
        if (display == null) return null;
        android.graphics.Point size = new android.graphics.Point(); display.getRealSize(size);
        android.util.DisplayMetrics metrics = new android.util.DisplayMetrics(); display.getRealMetrics(metrics);
        return new JSONObject().put("coordinateSpace", "display").put("source", "observer-display-manager")
                .put("displayId", display.getDisplayId()).put("width", size.x).put("height", size.y)
                .put("rotation", display.getRotation()).put("density", metrics.densityDpi);
    }

    private static JSONArray windowGeometry(int did) throws Exception {
        JSONArray windows = new JSONArray();
        List<AccessibilityWindowInfo> list = windowsOf(did);
        if (list != null) for (AccessibilityWindowInfo window : list) {
            Rect bounds = new Rect(); window.getBoundsInScreen(bounds);
            windows.put(new JSONObject().put("id", window.getId()).put("focused", window.isFocused())
                    .put("bounds", new JSONArray().put(bounds.left).put(bounds.top).put(bounds.right).put(bounds.bottom)));
        }
        return windows;
    }

    private static JSONObject dispatch(JSONObject req) throws Exception {
        switch (req.optString("cmd")) {
            case "ping": return new JSONObject().put("ok", true).put("pong", true);
            case "dump": return dump(req);
            case "settext": return setText(req);
            case "click2": return click(req);
            case "tapnode": return tapNode(req);
            case "wait": return waitText(req);
            case "idle": return waitIdle(req);
            case "scroll": return scroll(req);
            case "list": return list(req);
            case "diag": return diag(req);
            case "snapshot": return BackgroundObservation.scene(windowsOf(req.optInt("displayId", -1)), req).put("ok", true);
            case "input_state": return inputState(req);
            case "notify": return notifyUser(req);
            case "preview_hint": {
                AccessibilityService observer = service;
                if (observer == null || !TaskPreviewRegistry.INSTANCE.mainDisplayAvailable(observer))
                    return new JSONObject().put("ok", false);
                boolean posted = new android.os.Handler(observer.getMainLooper()).post(() -> {
                    if (observer == service && TaskPreviewRegistry.INSTANCE.mainDisplayAvailable(observer))
                        EtaToastCenter.INSTANCE.show(observer, observer.getString(R.string.preview_recents_hint),
                                android.widget.Toast.LENGTH_LONG, true);
                });
                return new JSONObject().put("ok", posted);
            }
            default: return new JSONObject().put("ok", false).put("code", "UNKNOWN_CMD");
        }
    }

    private static List<AccessibilityWindowInfo> windowsOf(int did) {
        SparseArray<List<AccessibilityWindowInfo>> all = service.getWindowsOnAllDisplays();
        if (all == null) return null;
        int idx = all.indexOfKey(did < 0 ? 0 : did);
        return idx < 0 ? null : all.valueAt(idx);
    }

    private static List<AccessibilityNodeInfo> flatten(List<AccessibilityWindowInfo> list, int limit) {
        List<AccessibilityNodeInfo> out = new ArrayList<>();
        if (list == null) return out;
        for (AccessibilityWindowInfo w : list) {
            if (out.size() >= limit) break;
            // 键盘也显示在后台屏上（见引擎 keepKeyboardHere）：它的几十个键不是应用的内容，混进来会占满名额、
            // 把当前应用认成输入法。有没有键盘由 dump 的 keyboard 单独说。
            if (w.getType() == AccessibilityWindowInfo.TYPE_INPUT_METHOD) continue;
            AccessibilityNodeInfo root = w.getRoot();
            if (root == null) continue;
            ArrayDeque<AccessibilityNodeInfo> q = new ArrayDeque<>();
            q.add(root);
            while (!q.isEmpty() && out.size() < limit) {
                AccessibilityNodeInfo n = q.poll();
                if (n == null) continue;
                out.add(n);
                for (int i = 0; i < n.getChildCount() && out.size() + q.size() < limit; i++) {
                    AccessibilityNodeInfo ch = n.getChild(i);
                    if (ch != null) q.add(ch);
                }
            }
        }
        return out;
    }

    private static String textOf(AccessibilityNodeInfo n) {
        String t = n.getText() == null ? "" : n.getText().toString();
        if (t.isEmpty() && n.getContentDescription() != null) t = n.getContentDescription().toString();
        return t;
    }

    private static JSONObject dump(JSONObject req) throws Exception {
        int did = req.optInt("displayId", -1);
        int limit = req.optInt("limit", 250);
        List<AccessibilityWindowInfo> list = windowsOf(did);
        // Root geometry is authoritative. A missing observer entry can simply mean
        // that the App/observer has not published its window yet, not a lost display.
        if (list == null) return new JSONObject().put("ok", false).put("code", "WINDOW_NOT_READY")
                .put("reason", "OBSERVER_WINDOW_UNAVAILABLE").put("displayId", did).put("retryable", true)
                .put("message", "后台显示仍存在，但观察服务尚未提供窗口；可短暂等待后重新观察，不要因此重启应用或重放输入。");
        JSONArray nodes = new JSONArray();
        int count = 0;
        for (AccessibilityNodeInfo n : flatten(list, limit)) {
            if (!n.isVisibleToUser()) continue;
            Rect r = new Rect();
            n.getBoundsInScreen(r);
            if (r.isEmpty()) continue;
            JSONObject o = new JSONObject();
            o.put("cls", String.valueOf(n.getClassName()));
            o.put("pkg", String.valueOf(n.getPackageName()));
            o.put("text", n.getText() == null ? "" : n.getText().toString());
            o.put("desc", n.getContentDescription() == null ? "" : n.getContentDescription().toString());
            o.put("vid", n.getViewIdResourceName() == null ? "" : n.getViewIdResourceName());
            o.put("edit", n.isEditable());
            o.put("click", n.isClickable());
            o.put("scrollable", n.isScrollable());
            JSONArray actions = new JSONArray();
            for (AccessibilityNodeInfo.AccessibilityAction action : n.getActionList()) actions.put(action.getId());
            o.put("actions", actions);
            o.put("enabled", n.isEnabled());
            o.put("focused", n.isFocused());
            if (n.isCheckable()) o.put("checked", n.isChecked());
            o.put("selected", n.isSelected());
            o.put("password", n.isPassword());
            o.put("hint", n.getHintText() == null ? "" : n.getHintText().toString());
            o.put("bounds", new JSONArray().put(r.left).put(r.top).put(r.right).put(r.bottom));
            nodes.put(o);
            count++;
        }
        boolean keyboardVisible = false;
        for (AccessibilityWindowInfo w : list) if (w.getType() == AccessibilityWindowInfo.TYPE_INPUT_METHOD) {
            Rect bounds = new Rect(); w.getBoundsInScreen(bounds);
            if (!bounds.isEmpty()) keyboardVisible = true;
        }
        return new JSONObject().put("ok", true).put("displayId", did).put("count", count).put("nodes", nodes)
                .put("keyboard", new JSONObject().put("known", true).put("visible", keyboardVisible));
    }

    private static final long EDITOR_WAIT_MS = 500;

    private static JSONObject typeIntoEditor(String text, String pkg) throws Exception {
        if (android.os.Build.VERSION.SDK_INT < 33) return null;
        if (pkg.isEmpty() || !(service instanceof io.github.mangi.eta.agent.accessibility.AgentAccessibilityService)) return null;
        io.github.mangi.eta.agent.accessibility.AgentAccessibilityService.NodeActionResult result;
        // 刚点过输入框，系统接通输入要一小会儿。
        long deadline = SystemClock.elapsedRealtime() + EDITOR_WAIT_MS;
        while (true) {
            result = ((io.github.mangi.eta.agent.accessibility.AgentAccessibilityService) service).writeToEditor(text, true, pkg);
            if ("SENSITIVE_INPUT".equals(result.getCode())) return new JSONObject().put("ok", false)
                    .put("code", result.getCode()).put("message", result.getMessage());
            if (result.getOk() || SystemClock.elapsedRealtime() >= deadline) break;
            Thread.sleep(100);
        }
        if (!result.getOk()) return null;
        boolean verified = Boolean.TRUE.equals(result.getVerified());
        JSONObject out = new JSONObject().put("ok", true).put("verified", verified).put("via", "input_connection");
        if (!verified) out.put("readback", "").put("warning", "文字已提交给当前输入框，这个应用不让读回，请看截图核对");
        return out;
    }

    /**
     * D1: a text field is picked deliberately, not "the first one we found".
     *
     * Old behaviour: several editable fields + no viewId silently wrote into field 0,
     * `index` past the end was clamped to the last field, and a successful
     * performAction() was reported as success even when the field never changed.
     */
    private static JSONObject setText(JSONObject req) throws Exception {
        int did = req.optInt("displayId", -1);
        String text = req.optString("text", "");
        String viewId = req.optString("viewId", "");
        int index = req.optInt("index", -1);
        List<AccessibilityNodeInfo> fields = new ArrayList<>();
        for (AccessibilityNodeInfo n : flatten(windowsOf(did), 400)) {
            if (!n.isEditable() || !n.isEnabled() || !n.isVisibleToUser()) continue;
            if (!viewId.isEmpty()) {
                String v = n.getViewIdResourceName();
                if (v == null || !v.contains(viewId)) continue;
            }
            fields.add(n);
        }
        if (fields.isEmpty() && viewId.isEmpty() && index < 0) {
            // 屏上一个输入框节点都没有（应用不给节点树）：点过输入框以后，直接往当前输入连接里写。
            JSONObject typed = typeIntoEditor(text, req.optString("package"));
            if (typed != null) return typed;
        }
        if (fields.isEmpty()) {
            // C: 不只回一句 NO_EDITABLE——把屏上可点/有文字的节点作为候选返回，
            // 模型可以先 screen_click 点进某个控件再写，而不是瞎猜。
            JSONArray cand = new JSONArray();
            for (AccessibilityNodeInfo n : flatten(windowsOf(did), 400)) {
                if (cand.length() >= 12) break;
                String t = n.getText() == null ? "" : n.getText().toString().trim();
                String d = n.getContentDescription() == null ? ""
                        : n.getContentDescription().toString().trim();
                String v = n.getViewIdResourceName() == null ? "" : n.getViewIdResourceName();
                if (!n.isClickable() && t.isEmpty() && d.isEmpty()) continue;
                if (t.isEmpty() && d.isEmpty() && v.isEmpty()) continue;
                Rect r = new Rect();
                n.getBoundsInScreen(r);
                cand.put(new JSONObject()
                        .put("text", t.length() > 24 ? t.substring(0, 24) : t)
                        .put("desc", d.length() > 24 ? d.substring(0, 24) : d)
                        .put("vid", v)
                        .put("click", n.isClickable())
                        .put("bounds", new JSONArray().put(r.left).put(r.top).put(r.right).put(r.bottom)));
            }
            return new JSONObject().put("ok", false).put("code", "NO_EDITABLE").put("displayId", did)
                    .put("candidates", cand)
                    .put("hint", "没有可编辑输入框；可能要先 screen_click 点进某个控件再写，或此屏本就没有输入框。");
        }

        if (req.has("index") && index < 0) {
            return new JSONObject().put("ok", false).put("code", "INDEX_OUT_OF_RANGE")
                    .put("have", fields.size()).put("requested", index)
                    .put("hint", "index starts at 0; omit it entirely to use the only field");
        }
        if (index >= 0) {
            if (index >= fields.size())
                return new JSONObject().put("ok", false).put("code", "INDEX_OUT_OF_RANGE")
                        .put("have", fields.size()).put("requested", index);
        } else if (fields.size() > 1) {
            // even with a view_id: two matches are still two different fields
            JSONArray cand = new JSONArray();
            for (int i = 0; i < fields.size(); i++) {
                AccessibilityNodeInfo f = fields.get(i);
                Rect r = new Rect();
                f.getBoundsInScreen(r);
                CharSequence hint = f.getHintText();
                cand.put(new JSONObject().put("index", i)
                        .put("hint", hint == null ? "" : hint.toString())
                        .put("vid", f.getViewIdResourceName() == null ? "" : f.getViewIdResourceName())
                        .put("text", f.getText() == null ? "" : f.getText().toString())
                        .put("bounds", new JSONArray().put(r.left).put(r.top).put(r.right).put(r.bottom)));
            }
            return new JSONObject().put("ok", false).put("code", "AMBIGUOUS")
                    .put("count", fields.size()).put("candidates", cand)
                    .put("hint", "pass index or view_id to pick one of the candidates");
        }

        AccessibilityNodeInfo target = fields.get(index >= 0 ? index : 0);
        if (target.isPassword()) return new JSONObject().put("ok", false).put("code", "SENSITIVE_INPUT")
                .put("message", "密码框不能由助手填写");
        // Deliberately no ACTION_FOCUS: SET_TEXT does not need it, and focusing a field
        // on the hidden display pulls the system input focus (and the user's keyboard)
        // over to that display, which shows up as "typing keeps getting interrupted".
        Bundle b = new Bundle();
        b.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text);
        boolean ok = target.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, b);
        if (!ok) {
            // 有节点但不接受直接写（部分网页和自绘输入框）：先让它拿到光标，改走输入连接；还不行由调用方粘贴。
            // 旧版没有输入连接。只在已有焦点的后台输入框粘贴，不从主屏抢键盘。
            boolean focused = target.isFocused() || (android.os.Build.VERSION.SDK_INT >= 33 &&
                    (target.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
                    || target.performAction(AccessibilityNodeInfo.ACTION_CLICK)));
            JSONObject typed = focused ? typeIntoEditor(text, req.optString("package")) : null;
            if (typed != null) return typed;
            return new JSONObject().put("ok", false).put("code", "SET_TEXT_REJECTED").put("focused", focused)
                    .put("error", "这个输入框不接受直接写入");
        }

        // performAction()==true only means the framework accepted the request; several
        // ROMs clamp or reformat the value afterwards, so read it back
        boolean verified = false;
        String readback = "";
        boolean refreshed = false;
        long deadline = SystemClock.elapsedRealtime() + 600;
        while (true) {
            Thread.sleep(60);
            refreshed = target.refresh();
            if (!refreshed) break;          // stale node: cannot prove anything
            CharSequence rb = target.getText();
            readback = rb == null ? "" : rb.toString();
            verified = !target.isPassword() && text.equals(target.isShowingHintText() ? "" : (rb == null ? "" : rb.toString()));
            // One optimistic SET_TEXT echo is not enough: allow framework/Flutter state to settle.
            if ((verified && SystemClock.elapsedRealtime() >= deadline - 300) || SystemClock.elapsedRealtime() >= deadline) break;
        }
        JSONObject out = new JSONObject().put("ok", ok).put("verified", verified)
                .put("readback", target.isPassword() ? JSONObject.NULL : readback)
                .put("verificationScope", "node_text_after_settle");
        if (!refreshed) out.put("warning", "节点刷新失败，无法确认写入结果");
        else if (!verified) out.put("warning", "写入已提交但回读不一致，输入框可能改写了内容");
        return out;
    }

    /**
     * Tap by coordinate without injecting touch.
     *
     * Injected MotionEvents make the hidden display's window the system input target,
     * which drags the input focus (and the user's keyboard) over to that display. A node
     * action clicks the same widget without touching the input pipeline.
     */
    private static JSONObject tapNode(JSONObject req) throws Exception {
        int did = req.optInt("displayId", -1);
        int x = req.optInt("x", -1), y = req.optInt("y", -1);
        long hold = req.optLong("holdMs", 0);
        if (x < 0 || y < 0) return new JSONObject().put("ok", false).put("code", "BAD_ARGUMENT");
        AccessibilityNodeInfo clickable = null;
        long smallestArea = Long.MAX_VALUE;
        for (AccessibilityNodeInfo n : flatten(windowsOf(did), 800)) {
            if (!n.isVisibleToUser() || !n.isEnabled()) continue;
            Rect r = new Rect();
            n.getBoundsInScreen(r);
            if (!r.contains(x, y)) continue;
            // A game's SurfaceView/container cannot represent a coordinate-specific button.
            String cls = String.valueOf(n.getClassName());
            if (cls.contains("SurfaceView") || cls.contains("TextureView") || cls.contains("UnityPlayer")) continue;
            boolean actionable = hold > 0 ? n.isLongClickable() : n.isClickable();
            long area = (long) r.width() * r.height();
            if (actionable && (!textOf(n).isEmpty() || n.getViewIdResourceName() != null) && area < smallestArea) {
                clickable = n;
                smallestArea = area;
            }
        }
        AccessibilityNodeInfo target = clickable;
        if (target == null) return new JSONObject().put("ok", false).put("code", "NO_NODE");
        String before = signature(did);
        boolean ok = target.performAction(hold > 0
                ? AccessibilityNodeInfo.ACTION_LONG_CLICK
                : AccessibilityNodeInfo.ACTION_CLICK);
        boolean changed = false;
        // 500 ms: the engine follows an unchanged node click with a real touch (self-drawn
        // controls such as map route panels accept ACTION_CLICK but ignore it), so give a
        // working click enough time to show its effect before that fallback.
        long deadline = System.nanoTime() + 500_000_000L;
        while (ok && System.nanoTime() < deadline) {
            Thread.sleep(20);
            if (!signature(did).equals(before)) { changed = true; break; }
        }
        if (changed && target.isEditable()) {
            // Clicking a text field makes that app request the IME. On this ROM the hidden
            // display shares display group 0 with the real screen, so the keyboard is taken
            // away from whatever the user is typing in. Dropping focus right away keeps the
            // click but releases the IME.
            try {
                Thread.sleep(120);
                target.performAction(AccessibilityNodeInfo.ACTION_CLEAR_FOCUS);
            } catch (Throwable ignored) { }
        }
        Rect r = new Rect();
        target.getBoundsInScreen(r);
        return new JSONObject().put("ok", ok).put("changed", changed)
                .put("editable", target.isEditable())
                .put("target", textOf(target))
                .put("viewId", target.getViewIdResourceName() == null ? "" : target.getViewIdResourceName())
                .put("bounds", new JSONArray().put(r.left).put(r.top).put(r.right).put(r.bottom));
    }

    private static AccessibilityNodeInfo nearestClickable(AccessibilityNodeInfo n) {
        AccessibilityNodeInfo cur = n;
        for (int i = 0; i < 6 && cur != null; i++) {
            if (cur.isClickable()) return cur;
            cur = cur.getParent();
        }
        return n;
    }

    private static JSONObject click(JSONObject req) throws Exception {
        int did = req.optInt("displayId", -1);
        String viewId = req.optString("viewId", "");
        String text = req.optString("text", "");
        String desc = req.optString("desc", "");
        boolean exact = req.optBoolean("exact", true);
        int index = req.optInt("index", -1);
        List<AccessibilityNodeInfo> hits = new ArrayList<>();
        for (AccessibilityNodeInfo n : flatten(windowsOf(did), 500)) {
            if (!n.isVisibleToUser() || !n.isEnabled()) continue;
            boolean ok;
            if (!viewId.isEmpty()) {
                String v = n.getViewIdResourceName();
                ok = v != null && (exact ? v.equals(viewId) : v.contains(viewId));
            } else {
                String nt = n.getText() == null ? "" : n.getText().toString();
                String nd = n.getContentDescription() == null ? "" : n.getContentDescription().toString();
                boolean t = !text.isEmpty() && (exact ? nt.equals(text) : nt.contains(text));
                boolean d = !desc.isEmpty() && (exact ? nd.equals(desc) : nd.contains(desc));
                ok = t || d;
            }
            if (ok) hits.add(n);
        }
        if (hits.isEmpty()) {
            // "not found" alone makes the model dump the screen and guess. Hand back the
            // clickable things that ARE on this screen so it can pick one and move on.
            JSONArray cand = new JSONArray();
            for (AccessibilityNodeInfo n : flatten(windowsOf(did), 400)) {
                if (cand.length() >= 12) break;
                String t = n.getText() == null ? "" : n.getText().toString().trim();
                String d = n.getContentDescription() == null ? ""
                        : n.getContentDescription().toString().trim();
                String v = n.getViewIdResourceName() == null ? "" : n.getViewIdResourceName();
                if (!n.isClickable() && t.isEmpty() && d.isEmpty()) continue;
                if (t.isEmpty() && d.isEmpty() && v.isEmpty()) continue;
                Rect r = new Rect();
                n.getBoundsInScreen(r);
                cand.put(new JSONObject().put("text", t.length() > 24 ? t.substring(0, 24) : t)
                        .put("desc", d.length() > 24 ? d.substring(0, 24) : d)
                        .put("vid", v)
                        .put("click", n.isClickable())
                        .put("bounds", new JSONArray().put(r.left).put(r.top)
                                .put(r.right).put(r.bottom)));
            }
            return new JSONObject().put("ok", false).put("code", cand.length() == 0 ? "NO_NODES" : "NOT_FOUND")
                    .put("candidates", cand)
                    .put("hint", cand.length() == 0 ? "此页没有可匹配的节点，请使用 screen_shot 与截图坐标操作" :
                            "use one of the candidates (text/desc/vid) or tap a coordinate");
        }
        if (req.has("index") && index < 0) {
            return new JSONObject().put("ok", false).put("code", "INDEX_OUT_OF_RANGE")
                    .put("have", hits.size()).put("requested", index);
        }
        if (hits.size() > 1 && index < 0) {
            return new JSONObject().put("ok", false).put("code", "AMBIGUOUS").put("count", hits.size());
        }
        if (index >= hits.size()) {
            // clamping to the last hit used to turn a bad index into a click somewhere else
            return new JSONObject().put("ok", false).put("code", "INDEX_OUT_OF_RANGE")
                    .put("have", hits.size()).put("requested", index);
        }
        AccessibilityNodeInfo picked = hits.get(index < 0 ? 0 : index);
        AccessibilityNodeInfo clickable = nearestClickable(picked);
        boolean editableTarget = picked.isEditable();
        String before = signature(did);
        boolean ok = clickable.performAction(AccessibilityNodeInfo.ACTION_CLICK);
        boolean changed = false;
        long deadline = System.nanoTime() + 250_000_000L;
        while (ok && System.nanoTime() < deadline) {
            Thread.sleep(50);
            if (!signature(did).equals(before)) { changed = true; break; }
        }
        if (changed && editableTarget) {
            // same reason as tapNode: a clicked text field would otherwise pull the IME
            // onto the hidden display and hide the user's keyboard
            try {
                Thread.sleep(120);
                picked.performAction(AccessibilityNodeInfo.ACTION_CLEAR_FOCUS);
            } catch (Throwable ignored) { }
        }
        Rect r = new Rect();
        clickable.getBoundsInScreen(r);
        return new JSONObject().put("ok", ok).put("changed", changed)
                .put("bounds", new JSONArray().put(r.left).put(r.top).put(r.right).put(r.bottom));
    }

    private static String signature(int did) throws Exception {
        return BackgroundObservation.scene(windowsOf(did), new JSONObject()).optString("fingerprint");
    }

    private static long lastEventFor(int did) {
        synchronized (lastEventByDisplay) {
            if (did < 0) return lastEventAt;
            int i = lastEventByDisplay.indexOfKey(did);
            if (i < 0) {
                long now = SystemClock.elapsedRealtime();
                lastEventByDisplay.put(did, now);
                return now;
            }
            return lastEventByDisplay.valueAt(i);
        }
    }

    private static JSONObject waitText(JSONObject req) throws Exception {
        int did = req.optInt("displayId", -1);
        String needle = req.optString("text", "");
        long timeout = req.optLong("timeoutMs", 8000);
        long t0 = SystemClock.elapsedRealtime();
        int checks = 0;
        while (SystemClock.elapsedRealtime() - t0 < timeout) {
            checks++;
            for (AccessibilityNodeInfo n : flatten(windowsOf(did), 400)) {
                if (textOf(n).contains(needle)) {
                    Rect r = new Rect();
                    n.getBoundsInScreen(r);
                    return new JSONObject().put("ok", true)
                            .put("elapsedMs", SystemClock.elapsedRealtime() - t0).put("checks", checks)
                            .put("bounds", new JSONArray().put(r.left).put(r.top).put(r.right).put(r.bottom));
                }
            }
            int before = eventCount;
            for (int i = 0; i < 20 && eventCount == before; i++) Thread.sleep(10);
        }
        return new JSONObject().put("ok", false).put("code", "TIMEOUT");
    }

    /** 刚过去这么久之内的界面通知，算是等待开始前那个动作引起的。 */
    private static final long REACTED_MS = 250;

    /**
     * 等页面静下来。firstMs 给「动作刚发出」用：有了动静，静满 quietMs 就回；一直没有动静，等满 firstMs 就回。
     * 内容早就定了、只剩进度条或视频还在动的页面，也不等满 timeoutMs。
     */
    private static JSONObject waitIdle(JSONObject req) throws Exception {
        int did = req.optInt("displayId", -1);
        long quiet = req.optLong("quietMs", 400);
        long first = req.optLong("firstMs", 0);
        long timeout = req.optLong("timeoutMs", 8000);
        int checkMs = Math.max(20, req.optInt("checkMs", 200));
        long t0 = SystemClock.elapsedRealtime();
        boolean reacted = first <= 0 || t0 - lastEventFor(did) < REACTED_MS;
        String prev = signature(did);
        long lastChange = t0;
        while (SystemClock.elapsedRealtime() - t0 < timeout) {
            Thread.sleep(checkMs);
            long now = SystemClock.elapsedRealtime();
            String cur = signature(did);
            if (!cur.equals(prev)) { prev = cur; lastChange = now; reacted = true; }
            long eq = now - lastEventFor(did);
            long sq = now - lastChange;
            if (eq < now - t0) reacted = true;
            boolean still = eq >= quiet && sq >= quiet;
            if (reacted ? still || first > 0 && sq >= quiet * 2 : now - t0 >= Math.max(first, quiet)) {
                return new JSONObject().put("ok", true).put("elapsedMs", now - t0)
                        .put("quietMs", Math.min(eq, sq));
            }
        }
        return new JSONObject().put("ok", false).put("code", "TIMEOUT");
    }

    private static JSONObject scroll(JSONObject req) throws Exception {
        int did = req.optInt("displayId", -1);
        return BackgroundScroll.execute(req, () -> windowsOf(did));
    }

    private static JSONObject inputState(JSONObject req) throws Exception {
        int did = req.optInt("displayId", -1);
        String expected = req.optString("expectedPackage");
        JSONArray windows = new JSONArray();
        boolean ready = false;
        List<AccessibilityWindowInfo> all = windowsOf(did);
        if (all != null) for (AccessibilityWindowInfo window : all) {
            AccessibilityNodeInfo root = window.getRoot();
            Rect bounds = new Rect(); window.getBoundsInScreen(bounds);
            if (bounds.isEmpty() && root != null) root.getBoundsInScreen(bounds);
            String pkg = root == null ? "" : BackgroundObservation.value(root.getPackageName());
            boolean application = window.getType() == AccessibilityWindowInfo.TYPE_APPLICATION;
            boolean interactive = application || window.getType() == AccessibilityWindowInfo.TYPE_INPUT_METHOD
                    || window.getType() == AccessibilityWindowInfo.TYPE_SYSTEM;
            boolean matches = expected.isEmpty() || expected.equals(pkg);
            boolean containsPoint = !req.has("x") || bounds.contains(req.optInt("x"), req.optInt("y"));
            boolean visible = !bounds.isEmpty() && (root != null && root.isVisibleToUser() || window.isFocused() || window.isActive());
            if (interactive && visible && matches && containsPoint) ready = true;
            windows.put(new JSONObject().put("id", window.getId()).put("package", pkg)
                    .put("type", window.getType()).put("focused", window.isFocused()).put("active", window.isActive())
                    .put("visible", visible).put("bounds", BackgroundObservation.rect(bounds)));
        }
        return new JSONObject().put("ok", true).put("ready", ready).put("displayId", did)
                .put("expectedPackage", expected).put("windows", windows)
                .put("reason", ready ? "VISIBLE_TARGET_WINDOW" : "NO_VISIBLE_TARGET_WINDOW")
                .put("hint", "窗口可见仅表示可以尝试输入；焦点单独报告，动作效果须查看 outcome/after。");
    }

    private static JSONObject list(JSONObject req) throws Exception {
        int did = req.optInt("displayId", -1);
        int maxRows = req.optInt("maxRows", 40);
        int tol = req.optInt("tolerance", 40);
        List<Object[]> items = new ArrayList<>();
        for (AccessibilityNodeInfo n : flatten(windowsOf(did), 500)) {
            if (!n.isVisibleToUser()) continue;
            String t = textOf(n).trim();
            if (t.isEmpty()) continue;
            Rect r = new Rect();
            n.getBoundsInScreen(r);
            if (r.isEmpty()) continue;
            items.add(new Object[]{(r.top + r.bottom) / 2, r.left, t});
        }
        items.sort(new Comparator<Object[]>() {
            public int compare(Object[] a, Object[] b) {
                int ya = (Integer) a[0], yb = (Integer) b[0];
                if (Math.abs(ya - yb) > tol) return Integer.compare(ya, yb);
                return Integer.compare((Integer) a[1], (Integer) b[1]);
            }
        });
        JSONArray rows = new JSONArray();
        JSONArray cur = null;
        int curY = Integer.MIN_VALUE;
        for (Object[] it : items) {
            int y = (Integer) it[0];
            if (cur == null || Math.abs(y - curY) > tol) {
                if (cur != null && rows.length() < maxRows) rows.put(cur);
                if (rows.length() >= maxRows) break;
                cur = new JSONArray();
                curY = y;
            }
            cur.put(new JSONObject().put("t", it[2]));
        }
        if (cur != null && cur.length() > 0 && rows.length() < maxRows) rows.put(cur);
        return new JSONObject().put("ok", true).put("rows", rows).put("rowCount", rows.length())
                .put("hint", rows.length() == 0 ? "没有可读文字节点不代表画面为空；游戏和画布请改用 screen_shot" : "");
    }

    private static JSONObject diag(JSONObject req) throws Exception {
        int did = req.optInt("displayId", -1);
        List<AccessibilityNodeInfo> all = flatten(windowsOf(did), 400);
        List<String> texts = new ArrayList<>();
        int edit = 0, click = 0;
        String pkg = "";
        for (AccessibilityNodeInfo n : all) {
            if (n.isEditable()) edit++;
            if (n.isClickable()) click++;
            String t = textOf(n).trim();
            if (!t.isEmpty() && texts.size() < 20) texts.add(t.length() > 40 ? t.substring(0, 40) : t);
            if (pkg.isEmpty() && n.getPackageName() != null) pkg = n.getPackageName().toString();
        }
        JSONArray windows = new JSONArray();
        List<AccessibilityWindowInfo> visible = windowsOf(did);
        if (visible != null) for (AccessibilityWindowInfo window : visible) {
            AccessibilityNodeInfo root = window.getRoot();
            Rect bounds = new Rect(); window.getBoundsInScreen(bounds);
            windows.put(new JSONObject().put("id", window.getId()).put("focused", window.isFocused())
                    .put("active", window.isActive()).put("type", window.getType())
                    .put("package", root == null ? "" : String.valueOf(root.getPackageName()))
                    .put("bounds", new JSONArray().put(bounds.left).put(bounds.top).put(bounds.right).put(bounds.bottom)));
        }
        return new JSONObject().put("ok", true).put("displayId", did).put("package", pkg)
                .put("inputState", inputState(req))
                .put("windows", windows).put("windowCount", windows.length())
                .put("visualOnly", texts.isEmpty() && edit == 0 && click == 0)
                .put("hint", texts.isEmpty() ? "此页面未暴露可读文字节点；游戏/画布界面请使用 screen_shot 与截图坐标操作" : "节点 bounds 使用显示屏原始像素")
                .put("nodeCount", all.size()).put("editables", edit).put("clickables", click)
                .put("texts", new JSONArray(texts)).put("eventCount", eventCount)
                .put("sinceLastEventMs", SystemClock.elapsedRealtime() - lastEventAt);
    }

    private static JSONObject notifyUser(JSONObject req) throws Exception {
        String title = req.optString("title", "任务完成");
        String text = req.optString("text", "");
        String component = req.optString("open", "");
        android.app.NotificationManager nm = service.getSystemService(android.app.NotificationManager.class);
        nm.createNotificationChannel(new android.app.NotificationChannel(
                "eta-bg", "后台任务", android.app.NotificationManager.IMPORTANCE_DEFAULT));
        // A plain am-start only *resumes* a task that sits on the hidden display; it
        // never moves it to the main screen. So we open Eta itself and let it run the
        // handover engine command instead.
        Intent open = new Intent();
        open.setClassName(service.getPackageName(), "io.github.mangi.eta.ui.MainActivity");
        String target = component.contains("/")
                ? component.substring(0, component.indexOf('/')) : component;
        if (!target.isEmpty()) open.putExtra("eta_shadow_handover", target);
        open.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        android.app.PendingIntent pi = android.app.PendingIntent.getActivity(service, req.optString("sessionId", target).hashCode(), open,
                android.app.PendingIntent.FLAG_IMMUTABLE | android.app.PendingIntent.FLAG_UPDATE_CURRENT);
        android.app.Notification n = new android.app.Notification.Builder(service, "eta-bg")
                .setSmallIcon(android.R.drawable.stat_notify_more)
                .setContentTitle(title).setContentText(text)
                .setStyle(new android.app.Notification.BigTextStyle().bigText(text))
                .setAutoCancel(true).setContentIntent(pi).build();
        nm.notify("eta-bg:" + req.optString("sessionId", target), 2, n);
        return new JSONObject().put("ok", true);
    }
}
