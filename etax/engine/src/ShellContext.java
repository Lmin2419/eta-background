import android.content.Context;
import android.content.ContextWrapper;
import android.os.Handler;
import android.os.Looper;

/**
 * 31.1d：引擎以 shell 身份（uid 2000，由 PANG 内置无线调试部署）运行时用的 Context。
 *
 * 系统 Context 报的包名是 "android"；DisplayManager、剪贴板等会核对「包名属于调用方 uid」，
 * shell 身份下必须报 com.android.shell（scrcpy 也是这样做的）。以 Root 运行时不包这一层。
 * 启动应用照旧先走 startActivity，被拒后由 VDriveWorker 退回 `am start --display`
 * （后台屏归 shell 所有，shell 自己的 am 可以往上放应用）。
 */
class ShellContext extends ContextWrapper {
    static final String PACKAGE = "com.android.shell";
    static final int SHELL_UID = 2000;
    private Object display;
    private Object clipboard;

    private ShellContext(Context base) { super(base); }

    static Context wrapIfShell(Context system) {
        return android.os.Process.myUid() == SHELL_UID ? create(system) : system;
    }

    /**
     * 剪贴板一律按 com.android.shell 的名义用。shell 有后台读剪贴板的权限；Root 身份下系统不核对包名，
     * 而报 "android" 时系统会弹「已复制」浮窗。
     */
    static android.content.ClipboardManager clipboard(Context system) {
        Context shell = system instanceof ShellContext ? system : create(system);
        return (android.content.ClipboardManager) shell.getSystemService(Context.CLIPBOARD_SERVICE);
    }

    static boolean isShell() { return android.os.Process.myUid() == SHELL_UID; }

    @Override public String getPackageName() { return PACKAGE; }
    @Override public String getOpPackageName() { return PACKAGE; }
    /** Hidden in Context; overriding by signature keeps ContextImpl callers consistent. */
    public String getBasePackageName() { return PACKAGE; }
    @Override public Context getApplicationContext() { return this; }

    private static ShellContext create(Context base) {
        return android.os.Build.VERSION.SDK_INT >= 31 ? new Api31(base) : new ShellContext(base);
    }

    private static final class Api31 extends ShellContext {
        Api31(Context base) { super(base); }
        @Override public android.content.AttributionSource getAttributionSource() {
            return new android.content.AttributionSource.Builder(SHELL_UID).setPackageName(PACKAGE).build();
        }
    }

    @Override public synchronized Object getSystemService(String name) {
        try {
            if (Context.DISPLAY_SERVICE.equals(name)) {
                if (display == null) {
                    java.lang.reflect.Constructor<?> constructor = Class.forName("android.hardware.display.DisplayManager")
                            .getDeclaredConstructor(Context.class);
                    constructor.setAccessible(true);
                    display = constructor.newInstance(this);
                }
                return display;
            }
            if (Context.CLIPBOARD_SERVICE.equals(name)) {
                if (clipboard == null) {
                    java.lang.reflect.Constructor<?> constructor = Class.forName("android.content.ClipboardManager")
                            .getDeclaredConstructor(Context.class, Handler.class);
                    constructor.setAccessible(true);
                    clipboard = constructor.newInstance(this, new Handler(Looper.getMainLooper()));
                }
                return clipboard;
            }
        } catch (Throwable error) {
            System.err.println("shell context: " + name + " unavailable: " + error);
        }
        return super.getSystemService(name);
    }
}
