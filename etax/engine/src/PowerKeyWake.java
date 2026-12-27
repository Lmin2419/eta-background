/** A single authorised long press. No retries on lost, ambiguous or late acknowledgements. */
final class PowerKeyWake {
    static final String PACKAGE = "io.github.mangi.etax";
    static final String SERVICE = PACKAGE + "/io.github.mangi.eta.agent.voice.EtaVoiceInteractionService";
    static final String ACTIVITY = PACKAGE + "/io.github.mangi.eta.agent.voice.EtaVoiceAssistActivity";
    private final Shell shell;
    private final String user;

    interface Shell { Reply run(String... command); }

    static final class Reply {
        final int status;
        final String text;
        Reply(int status, String text) {
            this.status = status;
            this.text = text.trim();
        }

        // Android 16/17 VoiceInteractionManagerServiceShellCommand.handleError writes this
        // permission rejection to stdout and returns 1 BEFORE a session has been requested.
        // "callback failed" can even have status 0. Never replay on that or a timeout.
        boolean rejectedBeforeShow() {
            if (status == 1 && text.startsWith(
                    "Error calling showSessionForActiveService(): java.lang.SecurityException:") &&
                    text.contains("android.permission.ACCESS_VOICE_INTERACTION_SERVICE")) return true;
            return (status == 1 || status == 255) && text.equals("Unknown command: show");
        }
    }

    PowerKeyWake(Shell shell, String user) {
        this.shell = shell;
        this.user = user;
    }

    private String query(String... command) {
        Reply reply = shell.run(command);
        return reply != null && reply.status == 0 ? reply.text : null;
    }

    // Only launch-time, read-only lookups. A busy system can fail to answer a
    // query; never retry a different value or an operation with side effects.
    private String initialQuery(String... command) {
        String first = query(command);
        return first == null ? query(command) : first;
    }

    String startupFailure() {
        if (!user.equals(initialQuery("am", "get-current-user"))) return "USER";
        if (!SERVICE.equals(initialQuery("settings", "--user", user, "get", "secure",
                "voice_interaction_service"))) return "VOICE";
        if (!SERVICE.equals(initialQuery("settings", "--user", user, "get", "secure",
                "assistant"))) return "ASSISTANT";
        return null;
    }

    private boolean activeUser() {
        return user.equals(query("am", "get-current-user"));
    }

    private boolean assistantSelected() {
        return SERVICE.equals(query("settings", "--user", user, "get", "secure", "voice_interaction_service"))
                && SERVICE.equals(query("settings", "--user", user, "get", "secure", "assistant"));
    }

    boolean selectedForCurrentUser() {
        return activeUser() && assistantSelected();
    }

    private String readState() {
        return query("dumpsys", "activity", "--user", user, "service", SERVICE, "pang-recent");
    }

    private static boolean canShow(String state) {
        return state != null && state.contains("PANG_SHORTCUT=ON") && state.contains("PANG_RECENT=0")
                && !state.contains("PANG_RECENT=1") && !state.contains("PANG_SHORTCUT=OFF");
    }

    // false requests termination on removal or revoked consent. A user switch is temporary.
    boolean hold() {
        if (!activeUser()) return true;
        String app = query("cmd", "package", "path", "--user", user, PACKAGE);
        if (app == null || !app.startsWith("package:") || !assistantSelected()) return false;
        String state = readState();
        if (state != null && state.contains("PANG_SHORTCUT=OFF")) return false;
        if (!canShow(state)) return true;
        // onCloseSystemDialogs hides PANG too, so never dismiss AFTER starting either route.
        if (query("am", "broadcast", "--user", user, "-a",
                "android.intent.action.CLOSE_SYSTEM_DIALOGS") == null) return true;
        if (!selectedForCurrentUser() || !canShow(readState())) return true;

        Reply show = shell.run("cmd", "voiceinteraction", "show");
        if (show != null && show.rejectedBeforeShow() && selectedForCurrentUser() && canShow(readState())) {
            // Use only the installed public ASSIST activity. No Settings changes and no
            // access to a privileged API. It enters the normal lock-screen/session flow.
            shell.run("am", "start", "--user", user, "-a", "android.intent.action.ASSIST",
                    "-c", "android.intent.category.DEFAULT", "-n", ACTIVITY);
        }
        return true;
    }
}
