package com.eta.shadow;

import java.util.Locale;
import java.util.function.Consumer;

/** Accept only known lifecycle codes and durations from the installer on either transport. */
final class EngineDeployment {
    private enum Step {
        AUTH(30), PREPARE(5), VERIFY(8), STOP(21), REPLACE(4), START(5), HANDSHAKE(20), ROLLBACK(21), RESTORE(4);

        final int seconds;
        Step(int seconds) { this.seconds = seconds; }
    }

    private final Consumer<String> record;
    private Step step = Step.AUTH;
    private long started;
    private String failure;

    EngineDeployment(long now, Consumer<String> record) {
        this.started = now;
        this.record = record;
    }

    synchronized void accept(String line, long now) {
        if (line.startsWith("ETA_ENGINE_PHASE=")) {
            Step next;
            try { next = Step.valueOf(line.substring("ETA_ENGINE_PHASE=".length())); }
            catch (IllegalArgumentException ignored) { return; } // Unknown output cannot extend a deadline.
            if (next.ordinal() <= step.ordinal()) return;
            step = next;
            started = now;
        } else if (line.startsWith("ETA_ENGINE_DURATION=")) {
            String sample = line.substring("ETA_ENGINE_DURATION=".length());
            if (sample.matches(step.name() + "_[0-9]{1,6}ms")) record.accept(sample);
        } else if ("ETA_NO_ROOT".equals(line) || line.startsWith("ETA_ENGINE_ERROR=")) {
            failure = Engine.deploymentFailure(line, failure);
        } else if (step == Step.AUTH) {
            String message = line.toLowerCase(Locale.ROOT);
            if (message.contains("permission denied") || message.contains("access denied")
                    || message.contains("not allowed") || message.contains("request rejected")) {
                failure = "ROOT_DENIED";
            } else if (failure == null && (message.contains("connection refused")
                    || message.contains("cannot connect to daemon") || message.contains("daemon not running"))) {
                failure = "ROOT_MANAGER_UNAVAILABLE";
            }
        }
    }

    synchronized long remaining(long now) {
        // The on-device watchdog owns cancellation and rollback. Leave time for its exit message.
        return (step.seconds + 2) * 1000L - (now - started);
    }

    synchronized String timeout() { return failure != null ? failure : step.name() + "_TIMEOUT"; }

    synchronized String result(int exit) {
        if (failure != null) return failure;
        if (exit == 0) return null;
        if (exit == 137 || exit == 143) return "INSTALL_INTERRUPTED";
        return step == Step.AUTH ? "SU_IO_FAILED" : "INSTALL_FAILED";
    }

    static String spawnFailure(String message) {
        if (message != null && (message.contains("error=2,") || message.contains("ENOENT"))) return "NO_SU";
        return "SU_IO_FAILED";
    }

    static long bootRetry(String code, boolean previouslyGranted, long uptime, int attempts) {
        if (!previouslyGranted || !("ROOT_MANAGER_UNAVAILABLE".equals(code) || "NO_SU".equals(code))) return 0;
        long delay = Math.min(30_000L, 2000L << Math.min(attempts, 4));
        return uptime + delay < 180_000L ? delay : 0;
    }
}
