package com.eta.shadow;

import android.content.Context;
import android.os.SystemClock;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.io.PrintStream;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import io.github.mangi.eta.agent.device.EnginePreparation;
import io.github.mangi.eta.agent.device.RootAccess;

/**
 * 自启后台虚拟屏引擎（etax）。
 *
 * 引擎是一个需要 root 的常驻进程（uid 0 的 app_process），监听 127.0.0.1:8733。
 * 它的 dex 和启动脚本随 APK 打包在 assets 里；这个类负责：把 assets 释放到
 * /data/local/tmp/eta/，再用 su 跑 vd.sh 把引擎拉起来。装完 APK、授一次 root，
 * 就不用再手动 `sh vd.sh`。
 *
 * 启动实际工作放在一个后台 worker 里跑（{@link #kickWorker}），冷启动最坏要十几秒，
 * 调用方（{@link #ensureRunningBounded}）只做有界等待，不会把一次 screen_* 调用卡死。
 * 普通（未 root）手机上 su 会直接失败，这里静默吞掉，只把失败原因记进 {@link #reasonHint()}。
 */
public final class Engine {

    private static final String TAG = "EtaShadow";
    static final int ENGINE_PORT = 8733;

    /** {@link #ensureRunningBounded} 的返回态。 */
    public static final int UP = 0;        // 引擎已就绪
    public static final int STARTING = 1;  // 还在后台启动，稍后重试
    public static final int FAILED = 2;    // 启动失败（无 root / 没打进包 等）

    /** assets 里的路径 → 释放到 /data/local/tmp/eta/ 下的文件名。 */
    private static final String[][] PAYLOAD = {
            {"vdrive.dex", "vdrive.dex"},
            {"vdrive.version", "vdrive.version"},
            {"eta-engine/vd.sh", "vd.sh"},
            {"eta-engine/install_vdrive.sh", "install_vdrive.sh"},
            {"eta-engine/check_pair.sh", "check_pair.sh"},
    };

    private static final AtomicBoolean WORKER_BUSY = new AtomicBoolean(false);
    private static volatile long lastAttemptAt = 0L;
    private static volatile String lastReason = null;
    private static volatile String connectionReason = null;
    private static volatile String bundledVer = null;
    private static volatile String bundledHash;
    private static volatile long nextAttemptAt;
    private static int failures;

    private Engine() {}

    // ------------------------------------------------------------- public API

    /**
     * 供工具预检用：有界地确保引擎在跑。已在跑立即返回 UP；否则在后台 worker 里启动，
     * 最多等 {@code waitMs}。等不到但还在启动中返回 STARTING（让模型过几秒重试），
     * 明确失败（无 root / 没打进包）返回 FAILED。
     */
    public static int ensureRunningBounded(Context ctx, long waitMs) {
        if (isReady(ctx, 800)) return UP;
        if (ctx == null) { lastReason = "NO_CONTEXT"; return FAILED; }
        kickWorker(ctx);
        if (!WORKER_BUSY.get() && lastReason != null) return FAILED;
        long deadline = SystemClock.elapsedRealtime() + waitMs;
        while (SystemClock.elapsedRealtime() < deadline) {
            if (isReady(ctx, 500)) return UP;
            if (!WORKER_BUSY.get() && lastReason != null) return FAILED;
            if ("STARTING".equals(lastReason)) return STARTING;
            try { Thread.sleep(300); } catch (InterruptedException e) { break; }
        }
        if (isReady(ctx, 500)) return UP;
        return WORKER_BUSY.get() ? STARTING : FAILED;
    }

    /** 开机/服务连上/引擎掉线时预热：只负责把 worker 踢起来，不阻塞调用方。 */
    public static void warm(Context ctx) {
        if (ctx != null) kickWorker(ctx);
    }

    /** 失败时给工具调用返回的可读提示。 */
    public static String reasonHint() {
        return hintFor(recoveryCode(null));
    }

    static void systemConnectionLost() { connectionReason = "SYSTEM_RESTARTED"; }

    private static String recoveryCode(String currentCode) {
        String failure = lastReason;
        if (failure != null) return failure;
        if ("SYSTEM_RESTARTED".equals(currentCode) || "UNAUTHORIZED".equals(currentCode)) return currentCode;
        failure = connectionReason;
        return failure != null ? failure : WORKER_BUSY.get() ? "STARTING" : "ENGINE_DOWN";
    }

    static org.json.JSONObject recoveryStatus(String currentCode) throws org.json.JSONException {
        return new org.json.JSONObject().put("code", recoveryCode(currentCode))
                .put("inProgress", WORKER_BUSY.get())
                .put("retryAfterMs", Math.max(0L, nextAttemptAt - SystemClock.elapsedRealtime()))
                .put("lastDeploymentCode", lastReason == null ? org.json.JSONObject.NULL : lastReason);
    }

    static String hintFor(String r) {
        if ("NOT_BUNDLED".equals(r)) {
            return "后台虚拟屏引擎没有打进这个 APK（assets 里没有 vdrive.dex）。"
                    + "请把引擎放进 etax/engine/ 再重新编译。";
        }
        if ("NO_ROOT".equals(r)) {
            return "后台虚拟屏需要 root：没能拿到 root 权限。"
                    + "请确认手机已 root，并在 Magisk/KernelSU 里允许 io.github.mangi.etax 使用 root，然后重试。"
                    + "（刚重启过的话临时 root 已失效，需要先重新获取 root。）";
        }
        if (r != null && (r.startsWith("ADB_") || "ROOT_OWNED".equals(r) || "NOT_SHELL".equals(r))) return shellHint(r);
        if ("STAGE_FAILED".equals(r)) return "无法暂存 APK 内的引擎文件，请检查应用存储空间并导出诊断。";
        if ("SU_IO_FAILED".equals(r)) return "引擎部署通道中断，尚不能确定 Root 是否可用，请导出诊断后重试。";
        if ("DEPLOY_BUSY".equals(r)) return "另一次后台引擎部署尚未结束，请稍后重试。";
        if ("PORT_BUSY".equals(r)) return "后台引擎端口 8733 仍被占用，恢复已中止并限制重试频率。"
                + "这不代表没有 Root；无法确认归属的占用进程不会被终止，请导出诊断查看部署结果。";
        if ("SYSTEM_RESTARTED".equals(r)) return "后台引擎与 Android 系统服务的连接已失效，正在按退避策略恢复 PANG 引擎。"
                + "这不代表没有 Root，也不需要重启手机；恢复后请重新打开后台屏幕，不要重放结果不确定的点击。";
        if ("STARTING".equals(r)) return "后台引擎正在恢复，请稍后检查状态；不要重复提交可能已执行的操作。";
        if ("PAIR_MISMATCH".equals(r)) return "运行中的后台引擎与当前 APK 不匹配，正在尝试部署配套引擎，请稍后检查状态。";
        if ("UNAUTHORIZED".equals(r)) return "后台引擎认证不匹配，需要重新部署配套引擎；不会绕过认证连接。";
        if (r != null && r.startsWith("TOKEN_")) return "后台引擎认证文件缺失、损坏或无法读取，请导出诊断；不会绕过认证启动。";
        if ("STOP_FAILED".equals(r) || "ROLLBACK_FAILED".equals(r)) return "未能确认引擎完全退出，已中止后续替换或回滚，请导出诊断。";
        if ("START_FAILED".equals(r) || "INSTALL_FAILED".equals(r) || "TIMEOUT".equals(r)) {
            return "后台引擎恢复尚未完成，已限制重试频率，请稍后重新打开后台屏幕；"
                    + "不要重复发送可能已执行的点击或消息。可在设置中导出诊断查看恢复结果。";
        }
        String hint = EnginePreparation.hint(ShadowSettings.app(), r);
        return hint != null ? hint : ShadowSettings.engineFixHint();
    }

    /** 免 Root 后台屏（实验）走内置无线调试时的提示。 */
    static String shellHint(String r) {
        String tail = "免 Root 后台屏依赖无线调试：重启手机后要重新启动一次；无线调试和 USB 调试都关掉时引擎会被系统停掉。"
                + "也可以先关掉「免 Root 后台屏」，AI 改在主屏上操作（无障碍），任务照样在后台继续。";
        if ("ADB_NOT_PAIRED".equals(r)) return "内置无线调试的配对已失效，请在「权限」页重新配对后再试。" + tail;
        if ("ADB_WIRELESS_DEBUGGING_OFF".equals(r) || "ADB_PORT_NOT_FOUND".equals(r)) {
            return "没连上无线调试：请连上 Wi-Fi，并在开发者选项里打开「无线调试」后重试。" + tail;
        }
        if ("ADB_TIMEOUT".equals(r)) return "无线调试响应超时，请稍后重试。" + tail;
        if ("ADB_TRANSFER_FAILED".equals(r)) return "引擎文件没能完整写进 /data/local/tmp，请检查存储空间后重试，或导出诊断。";
        if ("ROOT_OWNED".equals(r)) return "以前用 Root 部署的引擎目录还在，shell 身份改不了它。请在有 Root 时先启动一次引擎，或导出诊断。";
        return "经无线调试部署引擎没有成功，请导出诊断查看原因。" + tail;
    }

    // ------------------------------------------------------------- worker

    private static void kickWorker(final Context ctx) {
        long now = SystemClock.elapsedRealtime();
        if (now < nextAttemptAt) return;
        // 节流：最近一次尝试刚因终态原因失败（无 root / 没打进包），6s 内不再踢，避免反复弹授权框
        String r = lastReason;
        if (now - lastAttemptAt < 6000L && ("NO_ROOT".equals(r) || "NOT_BUNDLED".equals(r))) return;
        if (!WORKER_BUSY.compareAndSet(false, true)) return;   // 已有 worker 在跑
        lastAttemptAt = now;
        lastReason = null;
        EngineJournal.record(ctx, "engine_start", "requested");
        Thread t = new Thread(new Runnable() {
            public void run() {
                EnginePreparation.publish(true);
                try { doEnsure(ctx); }
                catch (Throwable error) { lastReason = "START_FAILED"; }
                finally {
                    EngineJournal.record(ctx, "engine_result", lastReason == null ? "ready" : lastReason);
                    if (lastReason == null) { failures = 0; nextAttemptAt = 0; }
                    else nextAttemptAt = SystemClock.elapsedRealtime() + Math.min(60000L, 5000L << Math.min(failures++, 4));
                    EnginePreparation.publish(false);
                    WORKER_BUSY.set(false);
                }
            }
        }, "eta-engine-start");
        t.setDaemon(true);
        t.start();
    }

    private static void doEnsure(Context ctx) {
        File stage = stageAssets(ctx);
        if (stage == null) { if (lastReason == null) lastReason = "NOT_BUNDLED"; return; }
        if (isReady(ctx, 1500)) {
            lastReason = null;
            ShadowSettings.markEngineReady(true);
            return;
        }
        ShadowSettings.markEngineReady(false);
        if (io.github.mangi.eta.agent.device.adb.EngineAdbDeploy.preferred()) deployOverAdb(ctx, stage);
        else deployWithRoot(ctx, buildScript(stage.getAbsolutePath()));
        boolean ready = isReady(ctx, 2000);
        ShadowSettings.markEngineReady(ready);
        if (ready) lastReason = null;
        else if (lastReason == null) lastReason = "START_FAILED";
    }

    static boolean isReady(Context ctx, int timeoutMs) {
        if (ctx == null) return false;
        try {
            org.json.JSONObject status = probeStatus(ctx, timeoutMs);
            String want = bundledVersion(ctx);
            boolean ready = status.optBoolean("ok") && status.optBoolean("healthy") && want != null
                    && want.equals(status.optString("build")) && bundledHash(ctx).equals(status.optString("dexSha256"));
            if (ready) { connectionReason = null; lastReason = null; }
            else if ("SYSTEM_RESTARTED".equals(status.optString("code"))) systemConnectionLost();
            else if ("UNAUTHORIZED".equals(status.optString("code"))) connectionReason = "UNAUTHORIZED";
            else if (status.optBoolean("ok") && status.optBoolean("healthy")) connectionReason = "PAIR_MISMATCH";
            return ready;
        } catch (Exception error) { return false; }
    }

    static org.json.JSONObject probeStatus(Context ctx, int timeoutMs) throws Exception {
        try (Socket socket = new Socket()) {
            socket.connect(new InetSocketAddress("127.0.0.1", ENGINE_PORT), Math.min(1000, timeoutMs));
            socket.setSoTimeout(timeoutMs);
            PrintStream out = new PrintStream(socket.getOutputStream(), true, "UTF-8");
            out.println(new org.json.JSONObject().put("cmd", "status").put("auth", EngineCredential.get(ctx)));
            String line = EngineWire.readLine(new BufferedReader(new InputStreamReader(socket.getInputStream(), "UTF-8")), 65536);
            if (line == null) throw new java.io.EOFException("engine closed health check");
            return new org.json.JSONObject(line.startsWith("RESULT:") ? line.substring(7) : line);
        }
    }

    private static String bundledHash(Context ctx) throws Exception {
        String hash = bundledHash;
        if (hash == null) try (InputStream input = ctx.getAssets().open("vdrive.dex")) {
            bundledHash = hash = EngineWire.sha256(input);
        }
        return hash;
    }

    private static String bundledVersion(Context ctx) {
        String v = bundledVer;
        if (v != null) return v;
        try (InputStream in = ctx.getAssets().open("vdrive.version")) {
            java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream();
            byte[] buf = new byte[256];
            int n;
            while ((n = in.read(buf)) > 0) bo.write(buf, 0, n);
            v = new String(bo.toByteArray(), "UTF-8").trim();
            bundledVer = v;
            return v;
        } catch (Throwable t) {
            return null;
        }
    }

    /**
     * 把 assets 里的引擎释放到应用私有目录（无需 root，总能写）。root 脚本随后从这里
     * 复制到 /data/local/tmp/eta/。逐字节核对内容，原子替换变化的私有副本。
     *
     * @return 释放目录；assets 里缺少引擎 dex 时返回 null。
     */
    private static File stageAssets(Context ctx) {
        File directory = new File(ctx.getFilesDir(), "eta-engine-stage");
        if (!directory.isDirectory() && !directory.mkdirs()) { lastReason = "STAGE_FAILED"; return null; }
        try {
            EngineCredential.get(ctx);
            // File locking also covers the accessibility and runtime processes.
            try (java.io.RandomAccessFile lock = new java.io.RandomAccessFile(new File(directory, ".stage.lock"), "rw");
                 java.nio.channels.FileLock held = lock.getChannel().lock()) {
                for (String[] payload : PAYLOAD) {
                    File target = new File(directory, payload[1]);
                    File temporary = new File(directory, payload[1] + ".new");
                    try {
                        copyAsset(ctx, payload[0], temporary);
                        boolean same = target.isFile() && java.util.Arrays.equals(
                                java.nio.file.Files.readAllBytes(target.toPath()), java.nio.file.Files.readAllBytes(temporary.toPath()));
                        if (!same) java.nio.file.Files.move(temporary.toPath(), target.toPath(),
                                java.nio.file.StandardCopyOption.ATOMIC_MOVE, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
                    } finally { temporary.delete(); }
                }
            }
            return directory;
        } catch (Exception error) {
            lastReason = error instanceof EngineWire.CredentialException
                    ? ((EngineWire.CredentialException) error).code : "STAGE_FAILED";
            android.util.Log.w(TAG, "stage engine failed: " + error.getClass().getSimpleName());
            return null;
        }
    }

    private static void copyAsset(Context ctx, String asset, File out) throws Exception {
        try (InputStream in = ctx.getAssets().open(asset); FileOutputStream stream = new FileOutputStream(out)) {
            byte[] buffer = new byte[8192];
            for (int count; (count = in.read(buffer)) != -1;) stream.write(buffer, 0, count);
            stream.getFD().sync();
        }
    }

    private static String quote(String value) { return "'" + value.replace("'", "'\\''") + "'"; }

    /** One installer owns stop, verification, atomic replacement and rollback. */
    private static String buildScript(String stage) {
        return "[ \"$(id -u 2>/dev/null)\" = 0 ] || { echo ETA_NO_ROOT; exit 97; }\n"
                + "echo ETA_ENGINE_PHASE=PREPARE\n"
                + "sh " + quote(stage + "/install_vdrive.sh") + " " + quote(stage) + "\n";
    }

    private static void deployWithRoot(Context ctx, String script) {
        EngineJournal.record(ctx, "engine_route", "root");
        for (int attempts = 0; ; attempts++) {
            String code = runSu(ctx, script);
            if (!"NO_SU".equals(code) && !"ROOT_MANAGER_UNAVAILABLE".equals(code)) {
                lastReason = code;
                return;
            }
            long now = SystemClock.elapsedRealtime();
            long delay = EngineDeployment.bootRetry(code, RootAccess.previouslyGranted(ctx), now, attempts);
            if (delay == 0) { lastReason = code; return; }
            lastReason = "STARTING";
            nextAttemptAt = now + delay;
            EngineJournal.record(ctx, "engine_retry", code + "_" + delay + "ms");
            try { Thread.sleep(delay); }
            catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                lastReason = "INSTALL_INTERRUPTED";
                return;
            }
            if (!RootAccess.previouslyGranted(ctx) || SystemClock.elapsedRealtime() >= 180_000L) {
                lastReason = code;
                return;
            }
            if (isReady(ctx, 500)) return;
        }
    }

    private static EngineDeployment monitor(Context ctx) {
        return new EngineDeployment(SystemClock.elapsedRealtime(),
                sample -> EngineJournal.record(ctx, "engine_step", sample));
    }

    /** Feed commands on stdin. The installer owns rollback, the app bounds a stuck su or transport. */
    private static String runSu(Context ctx, String script) {
        Process p = null;
        EngineDeployment progress = monitor(ctx);
        Thread reader = null;
        try {
            p = new ProcessBuilder("su").redirectErrorStream(true).start();
            final Process proc = p;
            reader = new Thread(() -> drain(proc, progress), "eta-engine-progress");
            reader.setDaemon(true);
            reader.start();
            try (OutputStream os = p.getOutputStream()) {
                os.write(script.getBytes("UTF-8"));
                os.write("\nexit $?\n".getBytes("UTF-8"));
            }
            while (true) {
                long left = progress.remaining(SystemClock.elapsedRealtime());
                if (left <= 0) {
                    p.destroyForcibly();
                    return progress.timeout();
                }
                if (p.waitFor(Math.min(500L, left), TimeUnit.MILLISECONDS)) break;
            }
            // su can exit before the pipe receives the final line.
            reader.join(1000);
            return progress.result(p.exitValue());
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            return "INSTALL_INTERRUPTED";
        } catch (java.io.IOException error) {
            if (p == null) return EngineDeployment.spawnFailure(error.getMessage());
            // A rejected su can close stdin before the write. Preserve a specific denial.
            if (reader != null) try { reader.join(1000); }
            catch (InterruptedException interrupted) { Thread.currentThread().interrupt(); }
            return progress.result(1);
        } finally {
            if (p != null) p.destroy();
        }
    }

    /** 31.1d 免 Root 后台屏（实验）：经内置无线调试以 shell 身份部署，安装脚本和 Root 是同一份。 */
    private static void deployOverAdb(Context ctx, File stage) {
        String[] names = new String[PAYLOAD.length + 1];
        for (int i = 0; i < PAYLOAD.length; i++) names[i] = PAYLOAD[i][1];
        names[PAYLOAD.length] = "engine.token";
        EngineJournal.record(ctx, "engine_route", "shell");
        try {
            io.github.mangi.eta.agent.device.adb.EngineAdbDeploy.Result result =
                    io.github.mangi.eta.agent.device.adb.EngineAdbDeploy.deployBlocking(ctx, stage, names);
            if (result.problem != null) { lastReason = result.problem; return; }
            EngineDeployment progress = monitor(ctx);
            progress.accept("ETA_ENGINE_PHASE=PREPARE", SystemClock.elapsedRealtime());
            for (String line : result.output.split("\n")) progress.accept(line.trim(), SystemClock.elapsedRealtime());
            lastReason = progress.result(result.exitCode);
        } catch (Throwable error) {
            lastReason = "ADB_FAILED";
            android.util.Log.w(TAG, "engine shell deployment: " + error.getClass().getSimpleName());
        }
    }

    static String deploymentFailure(String line, String previous) {
        if ("ETA_NO_ROOT".equals(line)) return "NO_ROOT";
        if (previous != null || !line.startsWith("ETA_ENGINE_ERROR=")) return previous;
        String code = line.substring("ETA_ENGINE_ERROR=".length());
        return code.matches("DEPLOY_BUSY|PORT_BUSY|PORT_CHECK_FAILED|PORT_CHECK_INTERRUPTED|CONTROL_PAYLOAD_MISSING|TOKEN_MISSING|TOKEN_INVALID|TOKEN_UNREADABLE|STOP_FAILED|START_FAILED|ROLLBACK_FAILED|ADB_TRANSFER_FAILED|ROOT_OWNED|NOT_SHELL|STORAGE_FAILED|INSTALL_INTERRUPTED|(VERIFY|STOP|REPLACE|START|HANDSHAKE|ROLLBACK|RESTORE)_TIMEOUT") ? code : previous;
    }

    private static void drain(Process p, EngineDeployment progress) {
        try (InputStream in = p.getInputStream()) {
            StringBuilder line = new StringBuilder();
            for (int value; (value = in.read()) != -1;) {
                if (value == '\n') {
                    progress.accept(line.toString().trim(), SystemClock.elapsedRealtime());
                    line.setLength(0);
                } else if (line.length() < 512) line.append((char)value);
            }
            progress.accept(line.toString().trim(), SystemClock.elapsedRealtime());
        } catch (java.io.IOException closed) {
            // The installer may already have reported its failure before su closed the pipe.
            android.util.Log.w(TAG, "engine output closed");
        }
    }
}
