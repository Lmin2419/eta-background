import static org.junit.Assert.*;

import java.nio.file.*;
import java.util.*;
import org.junit.*;
import org.junit.rules.TemporaryFolder;

public class OfflineGuardTest {
    @Rule public TemporaryFolder folder = new TemporaryFolder();
    private static final String GAME = "net.example.cards";

    /** 假系统：记住开关状态，按真命令的样子回答。 */
    private static final class Phone implements OfflineGuard.Shell {
        boolean supported = true, chain, broken;
        final Set<String> denied = new HashSet<>(), rules = new HashSet<>();
        final List<String> commands = new ArrayList<>();
        public String run(String command) {
            commands.add(command);
            if (command.startsWith("cmd connectivity") && !supported) return "Unknown command";
            if (command.contains("get-chain3-enabled")) return "chain:" + (chain ? "enabled" : "disabled") + "\n";
            if (command.contains("set-chain3-enabled")) { chain = command.contains("true"); return ""; }
            if (command.contains("set-package-networking-enabled")) {
                if (command.contains(" true ")) denied.remove(GAME); else if (!broken) denied.add(GAME);
                return "";
            }
            if (command.contains("get-package-networking-enabled")) return GAME + ":" + (denied.contains(GAME) ? "deny" : "allow") + "\n";
            if (command.startsWith("cmd package")) return "package:" + GAME + " uid:10123\npackage:" + GAME + ".beta uid:10124\n";
            String table = command.startsWith("ip6tables") ? "ip6tables" : "iptables";
            if (command.contains("echo CUT")) return rules.size() == 2 ? "CUT\n" : "";
            if (command.contains(" -I ")) { assertTrue(command.contains("--uid-owner 10123 ")); rules.add(table); }
            if (command.contains(" -D ")) rules.remove(table);
            return "";
        }
    }

    private Path marker() { return folder.getRoot().toPath().resolve("offline.package"); }

    @Test public void cutsOnlyThisAppAndPutsEverythingBack() throws Exception {
        Phone phone = new Phone();
        OfflineGuard guard = new OfflineGuard(phone, marker(), () -> false);
        assertTrue(guard.cut(GAME));
        assertTrue(phone.chain && phone.denied.contains(GAME));
        assertTrue(guard.holds(GAME));
        assertFalse(guard.holds("com.other.app"));
        phone.denied.clear(); // 用户或别的工具把网打开了
        assertFalse(guard.holds(GAME));
        phone.denied.add(GAME);
        guard.restore();
        assertFalse(guard.holds(GAME));
        assertFalse(phone.chain || phone.denied.contains(GAME) || Files.exists(marker()));
        int before = phone.commands.size();
        guard.restore();
        assertEquals(before, phone.commands.size());
    }

    @Test public void leavesTheSystemSwitchOnWhenSomeoneElseTurnedItOn() throws Exception {
        Phone phone = new Phone(); phone.chain = true;
        OfflineGuard guard = new OfflineGuard(phone, marker(), () -> false);
        assertTrue(guard.cut(GAME));
        guard.restore();
        assertTrue(phone.chain && phone.denied.isEmpty());
    }

    @Test public void refusesWhenTheNetworkIsStillOpen() throws Exception {
        Phone phone = new Phone(); phone.broken = true;
        assertFalse(new OfflineGuard(phone, marker(), () -> false).cut(GAME));
        assertFalse(phone.chain || Files.exists(marker()));
        Phone old = new Phone(); old.supported = false;
        assertFalse(new OfflineGuard(old, marker(), () -> false).cut(GAME));
        assertFalse(new OfflineGuard(new Phone(), marker(), () -> true).cut("bad;reboot"));
    }

    @Test public void olderSystemsNeedRoot() throws Exception {
        Phone old = new Phone(); old.supported = false;
        OfflineGuard guard = new OfflineGuard(old, marker(), () -> true);
        assertTrue(guard.cut(GAME));
        assertEquals(2, old.rules.size());
        guard.restore();
        assertTrue(old.rules.isEmpty());
    }

    @Test public void aNewEngineRestoresWhatTheKilledOneCut() throws Exception {
        Phone phone = new Phone();
        assertTrue(new OfflineGuard(phone, marker(), () -> false).cut(GAME));
        new OfflineGuard(phone, marker(), () -> false).restore();
        assertFalse(phone.chain || phone.denied.contains(GAME));
    }
}
