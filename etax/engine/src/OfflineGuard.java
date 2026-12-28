import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;

/**
 * 打开应用之前先断掉「这一个应用」的网，会话结束再恢复；断不掉就不让它启动。
 *
 * 安卓 15、16 实测系统有按应用的断网开关（connectivity 的 chain3），shell 和 Root 都能用，重启手机自动失效。
 * 没有这个开关的系统（实测安卓 14 就没有）只有 Root 能做，用 iptables。断了谁的网写在一个小文件里：引擎中途被杀，下次启动先恢复。
 */
final class OfflineGuard {
    interface Shell { String run(String command) throws Exception; }
    private static final String CHAIN = "cmd connectivity ";
    private final Shell shell;
    private final Path marker;
    private final java.util.function.BooleanSupplier root;

    OfflineGuard(Shell shell, Path marker, java.util.function.BooleanSupplier root) {
        this.shell = shell;
        this.marker = marker;
        this.root = root;
    }

    static boolean validPackage(String pkg) {
        return pkg != null && pkg.matches("[A-Za-z][A-Za-z0-9_]*(\\.[A-Za-z0-9_]+)+");
    }

    /** 真断开了才返回 true。 */
    synchronized boolean cut(String pkg) throws Exception {
        if (!validPackage(pkg)) return false;
        restore(); // 一次只断一个应用；上次没来得及恢复的先恢复
        String before = shell.run(CHAIN + "get-chain3-enabled 2>&1");
        boolean chain = before.contains("chain:");
        if (!chain && !root.getAsBoolean()) return false;
        // 先记下再动手：中间被杀，下次启动也知道要恢复谁。
        remember(pkg + " " + (chain ? before.contains("chain:enabled") ? "keep" : "chain" : "iptables"));
        if (chain) {
            shell.run(CHAIN + "set-chain3-enabled true 2>&1");
            shell.run(CHAIN + "set-package-networking-enabled false " + pkg + " 2>&1");
        } else {
            String uid = uid(pkg);
            if (uid.isEmpty()) { restore(); return false; }
            for (String table : new String[]{"iptables", "ip6tables"})
                shell.run(rule(table, "-C", uid) + " 2>/dev/null || " + rule(table, "-I", uid) + " 2>&1");
        }
        if (isCut(pkg, chain)) return true;
        restore();
        return false;
    }

    /** 现在是不是还断着这个应用的网。 */
    synchronized boolean holds(String pkg) throws Exception {
        String[] saved;
        try { saved = new String(Files.readAllBytes(marker), StandardCharsets.UTF_8).trim().split(" "); }
        catch (IOException none) { return false; }
        return saved.length == 2 && saved[0].equals(pkg) && isCut(pkg, !saved[1].equals("iptables"));
    }

    private boolean isCut(String pkg, boolean chain) throws Exception {
        if (chain) return shell.run(CHAIN + "get-chain3-enabled 2>&1").contains("chain:enabled")
                && shell.run(CHAIN + "get-package-networking-enabled " + pkg + " 2>&1").trim().endsWith("deny");
        String uid = uid(pkg);
        return shell.run(rule("iptables", "-C", uid) + " 2>/dev/null && "
                + rule("ip6tables", "-C", uid) + " 2>/dev/null && echo CUT").contains("CUT");
    }

    /** 恢复上次断掉的应用；没断过就什么都不做。 */
    synchronized void restore() {
        String[] saved;
        try { saved = new String(Files.readAllBytes(marker), StandardCharsets.UTF_8).trim().split(" "); }
        catch (IOException none) { return; }
        try {
            if (saved.length == 2 && validPackage(saved[0])) {
                if (saved[1].equals("iptables")) {
                    String uid = uid(saved[0]);
                    if (!uid.isEmpty()) for (String table : new String[]{"iptables", "ip6tables"})
                        shell.run(rule(table, "-D", uid) + " 2>&1");
                } else {
                    shell.run(CHAIN + "set-package-networking-enabled true " + saved[0] + " 2>&1");
                    if (saved[1].equals("chain")) shell.run(CHAIN + "set-chain3-enabled false 2>&1");
                }
            }
            Files.deleteIfExists(marker);
        } catch (Exception retryNextTime) {
            // 留着记录，下次释放或启动时再恢复。
        }
    }

    private void remember(String line) throws IOException {
        Files.write(marker, line.getBytes(StandardCharsets.UTF_8));
    }

    private String uid(String pkg) throws Exception {
        for (String line : shell.run("cmd package list packages -U " + pkg + " 2>&1").split("\n")) {
            String[] parts = line.trim().split("\\s+");
            if (parts.length >= 2 && parts[0].equals("package:" + pkg) && parts[1].matches("uid:[0-9]+"))
                return parts[1].substring(4);
        }
        return "";
    }

    private static String rule(String table, String action, String uid) {
        return table + " -w " + action + " OUTPUT ! -o lo -m owner --uid-owner " + uid + " -j REJECT";
    }
}
