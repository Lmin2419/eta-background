import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

/** One gesture across all physical devices. There is no forwarding or interception of input. */
final class PowerKeyGesture {
    static final int HOLD_MS = 450;
    private static final int DOUBLE_MS = 400;
    private static final int POWER = 116, UP = 115, DOWN = 114;
    interface Timer { void afterHold(Runnable check); }
    interface Clock { long now(); }
    private final Timer timer;
    private final Runnable show;
    private final Clock clock;
    private final Set<Integer> power = new HashSet<>(), volume = new HashSet<>();
    private long released = -DOUBLE_MS;
    private long generation;
    private boolean armed;

    PowerKeyGesture(Timer timer, Runnable show, Clock clock) {
        this.timer = timer;
        this.show = show;
        this.clock = clock;
    }

    private synchronized void accept(int device, int code, boolean pressed) {
        if (code == UP || code == DOWN) {
            int id = device * 2 + (code == UP ? 1 : 0);
            if (pressed) {
                volume.add(id);
                armed = false;
            } else volume.remove(id);
            return;
        }
        if (!pressed) {
            if (power.remove(device)) {
                armed = false;
                released = clock.now();
            }
            return;
        }
        if (!power.add(device) || power.size() != 1 || !volume.isEmpty() ||
                clock.now() - released < DOUBLE_MS) return;
        final long token = ++generation;
        armed = true;
        timer.afterHold(() -> {
            synchronized (this) {
                if (!armed || token != generation || power.isEmpty() || !volume.isEmpty()) return;
                armed = false;
            }
            show.run();
        });
    }

    synchronized void disconnected(int device) {
        power.remove(device);
        volume.remove(device * 2);
        volume.remove(device * 2 + 1);
        armed = false;
    }

    // Linux input_event uses two native longs for the timestamp. Skip it. Retain no
    // raw records, text or other key codes, even when a read is split across packets.
    void read(InputStream stream, int device, boolean wide) throws IOException {
        int size = wide ? 24 : 16;
        byte[] packet = new byte[size];
        ByteBuffer record = ByteBuffer.wrap(packet).order(ByteOrder.nativeOrder());
        try {
            int used = 0;
            for (;;) {
                int n = stream.read(packet, used, size - used);
                if (n < 0) return;
                used += n;
                if (used < size) continue;
                int type = record.getShort(size - 8);
                int code = record.getShort(size - 6);
                int value = record.getInt(size - 4);
                Arrays.fill(packet, (byte) 0);
                used = 0;
                if (type == 0 && code == 3) disconnected(device); // SYN_DROPPED: state no longer known
                if (type == 1 && (code == POWER || code == UP || code == DOWN) &&
                        (value == 0 || value == 1)) accept(device, code, value == 1);
            }
        } finally {
            Arrays.fill(packet, (byte) 0);
        }
    }
}
