package android.app;

/**
 * 只用于编译的桩：真实的 TaskStackListener 是系统 framework 里的隐藏类（ITaskStackListener.Stub 的子类），
 * 运行时由系统类加载器提供。build_engine.sh 只把 stubs/ 放进编译 classpath，不会打进 vdrive.dex。
 */
public abstract class TaskStackListener extends android.os.Binder {
    public TaskStackListener() { }

    public void onTaskMovedToFront(ActivityManager.RunningTaskInfo taskInfo) throws android.os.RemoteException { }

    public void onTaskMovedToFront(int taskId) throws android.os.RemoteException { }

    public void onActivityRestartAttempt(ActivityManager.RunningTaskInfo task, boolean homeTaskVisible,
            boolean clearedTask, boolean wasVisible) throws android.os.RemoteException { }
}
