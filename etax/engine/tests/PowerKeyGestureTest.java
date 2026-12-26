import java.io.ByteArrayInputStream;
import java.io.FilterInputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.List;

/** Synthetic evdev frames. No user input, device or Android service involved. */
public final class PowerKeyGestureTest {
    private final boolean wide;
    private long now;
    private int shown;
    private final List<Runnable> timers = new ArrayList<>();
    private final PowerKeyGesture gesture = new PowerKeyGesture(timers::add, () -> shown++, () -> now);
    PowerKeyGestureTest(boolean wide) { this.wide = wide; }

    private byte[] frame(int type, int code, int value) {
        ByteBuffer b = ByteBuffer.allocate(wide ? 24 : 16).order(ByteOrder.nativeOrder());
        b.position(b.capacity() - 8);
        return b.putShort((short) type).putShort((short) code).putInt(value).array();
    }

    private void key(int device, int code, int value) throws Exception {
        gesture.read(new FilterInputStream(new ByteArrayInputStream(frame(1, code, value))) {
            public int read(byte[] b, int offset, int length) throws IOException {
                return super.read(b, offset, Math.min(3, length));
            }
        }, device, wide);
    }

    private void hold(int expected) {
        now += PowerKeyGesture.HOLD_MS;
        for (Runnable timer : timers) timer.run();
        if (shown != expected) throw new AssertionError(now + " got=" + shown + " expected=" + expected);
    }

    private void run() throws Exception {
        key(1, 116, 1); now += 50; key(1, 116, 0); hold(0);
        key(1, 116, 1); key(1, 116, 2); hold(1); hold(1);
        key(1, 116, 0); now += 600;
        key(1, 116, 1); key(1, 116, 0); now += 130; key(1, 116, 1); hold(1);
        key(1, 116, 0); now += 600;
        key(1, 116, 1); key(2, 114, 1); key(2, 114, 0); hold(1);
        key(1, 116, 0); now += 600;
        key(2, 115, 1); key(1, 116, 1); key(2, 115, 0); hold(1);
        key(1, 116, 0); now += 600;
        key(1, 116, 1); key(2, 116, 1); hold(2); key(2, 116, 0); key(1, 116, 0); hold(2);
        key(1, 35, 1);
        gesture.read(new ByteArrayInputStream(frame(1,116,1), 0, 12), 1, wide); hold(2);
        key(1, 116, 1); gesture.disconnected(1); hold(2);
        key(1, 116, 1); gesture.read(new ByteArrayInputStream(frame(0,3,0)), 1, wide); hold(2);
        key(2, 116, 1); hold(3);
    }

    public static void main(String[] args) throws Exception {
        String a = "/dev/input/event0", b = "/dev/input/event1";
        java.util.Map<String, Boolean> devices = PowerKeySources.parse(
                "add device 1: " + a + "\n KEY (0001): 0072 0073\n" +
                "add device 2: " + b + "\n KEY (0001): 0001 0017\n  0074* 0075\n" +
                "add device 3: /dev/input/event4\n ABS (0003): 0074\n");
        if (devices.size() != 2 || devices.get(a) || !devices.get(b)) throw new AssertionError(devices);
        new PowerKeyGestureTest(false).run();
        new PowerKeyGestureTest(true).run();
    }
}
