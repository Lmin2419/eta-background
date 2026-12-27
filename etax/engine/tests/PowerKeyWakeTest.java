import java.util.ArrayList;
import java.util.List;

/** Exercises the production dispatch sequence, without starting any shell commands. */
public final class PowerKeyWakeTest {
    static final String DENIED = "Error calling showSessionForActiveService(): java.lang.SecurityException: "
            + "Access denied, requires: android.permission.ACCESS_VOICE_INTERACTION_SERVICE";
    static final String ON = "    PANG_SHORTCUT=ON\n    PANG_RECENT=0\n";

    static final class Fixture implements PowerKeyWake.Shell {
        private final List<String> effects = new ArrayList<>();
        private String current = "10", assistant = PowerKeyWake.SERVICE, voice = assistant, state = ON;
        private boolean uninstalled, blockClose;
        private PowerKeyWake.Reply reply = new PowerKeyWake.Reply(1, DENIED);
        private Runnable afterShow = () -> {};

        @Override public PowerKeyWake.Reply run(String... command) {
            String invocation = String.join(" ", command);
            switch (invocation) {
                case "am get-current-user": return ok(current);
                case "settings --user 10 get secure voice_interaction_service": return ok(voice);
                case "settings --user 10 get secure assistant": return ok(assistant);
                case "cmd package path --user 10 " + PowerKeyWake.PACKAGE:
                    return uninstalled ? null : ok("package:fixture");
                case "dumpsys activity --user 10 service " + PowerKeyWake.SERVICE + " pang-recent":
                    return state == null ? null : ok(state);
                case "am broadcast --user 10 -a android.intent.action.CLOSE_SYSTEM_DIALOGS":
                    effects.add("close");
                    return blockClose ? null : ok("Broadcast completed: result=0");
                case "cmd voiceinteraction show":
                    effects.add("show"); afterShow.run(); return reply;
                case "am start --user 10 -a android.intent.action.ASSIST -c android.intent.category.DEFAULT -n "
                        + PowerKeyWake.ACTIVITY:
                    effects.add("assist");
                    return ok("");
                default: throw new AssertionError(invocation);
            }
        }

        void expect(boolean keep, String sequence) {
            if (new PowerKeyWake(this, "10").hold() != keep ||
                    !sequence.equals(String.join(",", effects))) throw new AssertionError(effects);
        }
    }

    private static PowerKeyWake.Reply ok(String text) { return new PowerKeyWake.Reply(0, text); }
    public static void main(String[] args) {
        int[] reads = { 0 };
        Fixture selected = new Fixture();
        PowerKeyWake slow = new PowerKeyWake(cmd -> {
            if (++reads[0] == 1) return null;
            return selected.run(cmd);
        }, "10");
        if (slow.startupFailure() != null || reads[0] != 4) throw new AssertionError();
        selected.assistant = "other";
        if (!"ASSISTANT".equals(slow.startupFailure()) || reads[0] != 7) throw new AssertionError();
        selected.voice = "other";
        if (!"VOICE".equals(slow.startupFailure()) || reads[0] != 9) throw new AssertionError();
        selected.current = "0";
        if (!"USER".equals(slow.startupFailure()) || reads[0] != 10) throw new AssertionError();
        new Fixture().expect(true, "close,show,assist");
        Fixture unsupported = new Fixture();
        unsupported.reply = new PowerKeyWake.Reply(255, "Unknown command: show");
        unsupported.expect(true, "close,show,assist");
        for (PowerKeyWake.Reply reply : new PowerKeyWake.Reply[]{
            ok(""), ok("callback failed"), ok(DENIED), null, new PowerKeyWake.Reply(124, DENIED),
            new PowerKeyWake.Reply(1, "Callback not called in 5000 ms"),
            new PowerKeyWake.Reply(1, "showSessionForActiveService() returned false"),
            new PowerKeyWake.Reply(1, "Permission denied"), new PowerKeyWake.Reply(1, ""),
        }) {
            Fixture f = new Fixture(); f.reply = reply; f.expect(true, "close,show");
        }
        Fixture switched = new Fixture();
        switched.afterShow = () -> switched.current = "0";
        switched.expect(true, "close,show");
        Fixture other = new Fixture();
        other.afterShow = () -> other.assistant = "other";
        other.expect(true, "close,show");
        Fixture revoked = new Fixture();
        revoked.afterShow = () -> revoked.state = "PANG_SHORTCUT=OFF";
        revoked.expect(true, "close,show");
        Fixture recent = new Fixture();
        recent.afterShow = () -> recent.state = "PANG_SHORTCUT=ON\nPANG_RECENT=1";
        recent.expect(true, "close,show");
        Fixture blocked = new Fixture(); blocked.blockClose = true; blocked.expect(true, "close");
        Fixture missing = new Fixture(); missing.state = null; missing.expect(true, "");
        Fixture removed = new Fixture(); removed.uninstalled = true; removed.expect(false, "");
        Fixture off = new Fixture(); off.state = "PANG_SHORTCUT=OFF"; off.expect(false, "");
        Fixture changed = new Fixture(); changed.voice = "other"; changed.expect(false, "");
        Fixture wrong = new Fixture(); wrong.current = "0"; wrong.expect(true, "");
    }
}
