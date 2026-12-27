import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;

/** R moves stacks. All worker identities remain task ids. */
final class SystemTasks {
    private final boolean legacy;
    private final Method service, all, move, focused;
    private final Class<?> iface;

    SystemTasks(int sdk) throws Exception {
        legacy = sdk < 31;
        iface = Class.forName("android.app.IActivityTaskManager");
        service = method(Class.forName("android.app.ActivityTaskManager"), "getService");
        all = method(iface, legacy ? "getAllStackInfos" : "getAllRootTaskInfos");
        move = method(iface, legacy ? "moveStackToDisplay" : "moveRootTaskToDisplay", int.class, int.class);
        focused = method(iface, legacy ? "getFocusedStackInfo" : "getFocusedRootTaskInfo");
    }

    private static Method method(Class<?> owner, String name, Class<?>... args) {
        try {
            Method m = owner.getMethod(name, args);
            m.setAccessible(true);
            return m;
        } catch (ReflectiveOperationException | SecurityException missing) { return null; }
    }

    private Object manager() throws Exception {
        if (service == null) throw new IllegalStateException("Task service unavailable");
        return service.invoke(null);
    }

    List<?> snapshot() throws Exception {
        if (all == null) return null;
        List<?> result = (List<?>) all.invoke(manager());
        return legacy && result != null ? flatten(result) : result;
    }

    Object focused() throws Exception {
        return focused == null ? null : focused.invoke(manager());
    }

    void focus(int task) throws Exception {
        iface.getMethod("setFocusedTask", int.class).invoke(manager(), task);
    }

    void remove(int task) throws Exception {
        Method remove = method(iface, "removeTask", int.class);
        if (remove != null) remove.invoke(manager(), task);
    }

    void listen(Object listener, boolean enable) throws Exception {
        iface.getMethod(enable ? "registerTaskStackListener" : "unregisterTaskStackListener",
                Class.forName("android.app.ITaskStackListener")).invoke(manager(), listener);
    }

    /** Returns -1 for Binder success or the only valid id for am display move-stack. */
    int move(int task, int display) throws Exception {
        int id = legacy ? movableStack(snapshot(), task) : task;
        if (move != null) {
            try {
                move.invoke(manager(), id, display);
                return -1;
            } catch (ReflectiveOperationException error) {
                if (legacy) throw error;
            }
        }
        return id;
    }

    static int movableStack(List<?> tasks, int task) {
        if (tasks != null && task > 0) {
            for (Object item : tasks) {
                Row row = (Row) item;
                if (row.taskId == task && row.onlyTask && row.stackId >= 0) return row.stackId;
            }
        }
        throw new IllegalStateException("Missing task or shared stack, refusing whole-stack move");
    }

    static final class Row {
        public final int taskId, displayId, stackId;
        public final boolean visible, onlyTask;
        public final Object configuration, baseActivity, topActivity;
        Row(Object stack, int[] ids, int index, String[] names) throws Exception {
            Class<?> type = stack.getClass();
            stackId = type.getField("stackId").getInt(stack);
            displayId = type.getField("displayId").getInt(stack);
            taskId = ids[index];
            onlyTask = ids.length == 1;
            boolean top = index == ids.length - 1;
            visible = top && type.getField("visible").getBoolean(stack);
            configuration = type.getField("configuration").get(stack);
            topActivity = top ? type.getField("topActivity").get(stack) : null;
            String name = names != null && index < names.length ? names[index] : null;
            int slash = name == null ? -1 : name.indexOf('/');
            baseActivity = slash > 0 ? name.substring(0, slash) : topActivity;
        }
    }

    static List<Row> flatten(List<?> stacks) throws Exception {
        List<Row> rows = new ArrayList<>();
        for (Object stack : stacks) {
            Class<?> type = stack.getClass();
            int[] ids = (int[]) type.getField("taskIds").get(stack);
            if (ids == null) throw new IllegalStateException("Incomplete stack snapshot");
            String[] names = (String[]) type.getField("taskNames").get(stack);
            // Android R returns child tasks bottom to top. Present the top one first.
            for (int i = ids.length - 1; i >= 0; i--) rows.add(new Row(stack, ids, i, names));
        }
        return rows;
    }

    static boolean privilegedDisplay(int sdk, boolean shell) { return sdk >= 33 || !shell; }

    static void localIme(int sdk, int id) throws Exception {
        Object wm = Class.forName("android.view.WindowManagerGlobal").getMethod("getWindowManagerService").invoke(null);
        Class<?> iface = Class.forName("android.view.IWindowManager");
        if (sdk < 31) iface.getMethod("setShouldShowIme", int.class, boolean.class).invoke(wm, id, true);
        else iface.getMethod("setDisplayImePolicy", int.class, int.class).invoke(wm, id, 0);
    }
}
