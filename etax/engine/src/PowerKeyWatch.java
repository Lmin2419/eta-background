import java.io.*;
import java.nio.channels.FileLock;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/** Optional shell-only shortcut. Separate entry point, no transport, UI, event log or input injection. */
public final class PowerKeyWatch {
    private static final String PACKAGE = "io.github.mangi.etax";
    private static final String SERVICE = PACKAGE + "/io.github.mangi.eta.agent.voice.EtaVoiceInteractionService";
    private final String user;
    private final File home;
    private final AtomicInteger powerSources = new AtomicInteger();

    private PowerKeyWatch(String user) {
        this.user = user;
        home = new File("/data/local/tmp/eta-key-" + user);
    }

    public static void main(String[] args) {
        if (android.os.Process.myUid() != 2000 || args.length != 1 || !args[0].matches("0|[1-9][0-9]{0,4}")) return;
        PowerKeyWatch watcher = new PowerKeyWatch(args[0]);
        try (RandomAccessFile guard = new RandomAccessFile(new File(watcher.home, "instance"), "rw");
             FileLock lock = guard.getChannel().tryLock()) {
            if (lock != null) watcher.run();
        } catch (Exception denied) {
            // No diagnostics may contain a key, device description or app state.
        }
        System.exit(1);
    }

    private void run() throws Exception {
        if (!activeUser() || !assistantSelected()) return;
        String description = query("getevent", "-p");
        if (description == null) return;
        List<FileInputStream> inputs = new ArrayList<>();
        List<Boolean> power = new ArrayList<>();
        for (Map.Entry<String, Boolean> device : PowerKeySources.parse(description).entrySet()) {
            try {
                inputs.add(new FileInputStream(device.getKey()));
                power.add(device.getValue());
                if (device.getValue()) powerSources.incrementAndGet();
            } catch (IOException | SecurityException denied) { /* Try the next device. */ }
        }
        if (powerSources.get() == 0) return;
        ScheduledThreadPoolExecutor timer = new ScheduledThreadPoolExecutor(1);
        PowerKeyGesture gesture = new PowerKeyGesture(
            r -> timer.schedule(r, PowerKeyGesture.HOLD_MS, TimeUnit.MILLISECONDS),
            this::onHold, android.os.SystemClock::elapsedRealtime);
        for (int i = 0; i < inputs.size(); i++) {
            final int id = i;
            new Thread(() -> {
                try (FileInputStream input = inputs.get(id)) {
                    gesture.read(input, id, android.os.Process.is64Bit());
                } catch (IOException removed) {
                    // Losing the last readable power source ends this instance.
                } finally {
                    gesture.disconnected(id);
                    if (power.get(id) && powerSources.decrementAndGet() == 0) System.exit(1);
                }
            }, "shortcut-reader").start();
        }
        // Write only process identity, after the input devices have been opened.
        String[] stat;
        try (BufferedReader proc = new BufferedReader(new FileReader("/proc/self/stat"))) {
            stat = proc.readLine().split("\\s+");
        }
        File next = new File(home, "watch.new");
        try (FileWriter out = new FileWriter(next)) {
            out.write(android.os.Process.myPid() + " " + stat[21] + "\n");
        }
        if (!next.renameTo(new File(home, "watch.pid"))) return;
        new java.util.concurrent.CountDownLatch(1).await();
    }

    private boolean activeUser() {
        return user.equals(query("am", "get-current-user"));
    }

    private boolean assistantSelected() {
        return SERVICE.equals(query("settings", "--user", user, "get", "secure", "voice_interaction_service"));
    }

    private void onHold() {
        if (!activeUser()) return;
        String app = query("cmd", "package", "path", "--user", user, PACKAGE);
        if (app == null || !app.startsWith("package:") || !assistantSelected()) {
            // Uninstalled or switched assistants. Never redirect the button to another app.
            System.exit(0);
            return;
        }
        String recent = query("dumpsys", "activity", "--user", user, "service", SERVICE, "pang-recent");
        if (recent == null) return;
        if (recent.contains("PANG_SHORTCUT=OFF")) {
            System.exit(0);
            return;
        }
        if (!recent.contains("PANG_SHORTCUT=ON") || !recent.contains("PANG_RECENT=0") ||
                recent.contains("PANG_RECENT=1")) return;
        // Finish closing system dialogs before show: onCloseSystemDialogs also hides PANG.
        query("am", "broadcast", "--user", user, "-a", "android.intent.action.CLOSE_SYSTEM_DIALOGS");
        if (activeUser() && assistantSelected()) query("cmd", "voiceinteraction", "show");
    }

    /** Only fixed, bounded system queries. No shell expansion, no command input. */
    private static String query(String... arguments) {
        List<String> command = new ArrayList<>(Arrays.asList("/system/bin/timeout", "3"));
        command.addAll(Arrays.asList(arguments));
        Process child = null;
        try {
            child = new ProcessBuilder(command).redirectError(new File("/dev/null")).start();
            child.getOutputStream().close();
            try (InputStream output = child.getInputStream()) {
                ByteArrayOutputStream result = new ByteArrayOutputStream();
                byte[] block = new byte[4096];
                for (int n; (n = output.read(block)) != -1; ) {
                    if (result.size() + n > 256 * 1024) return null;
                    result.write(block, 0, n);
                }
                return child.waitFor() == 0 ? result.toString(StandardCharsets.UTF_8.name()).trim() : null;
            }
        } catch (Exception denied) {
            return null;
        } finally {
            if (child != null) child.destroy();
        }
    }
}
