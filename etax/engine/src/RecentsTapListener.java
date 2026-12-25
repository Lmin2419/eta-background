import android.app.ActivityManager;

/**
 * 系统「任务被切到最前」的回调（引擎 e53）。用户在多任务界面点后台屏上的应用时，系统只把它切到后台屏的最前面，
 * 主屏上什么也看不到；VDriveWorker 判断是用户点的（引擎没在动这个应用、主屏正显示多任务或桌面），就把应用挪到主屏。
 */
final class RecentsTapListener extends android.app.TaskStackListener {
    private final java.lang.ref.WeakReference<VDriveWorker> worker;

    RecentsTapListener(VDriveWorker worker) {
        this.worker = new java.lang.ref.WeakReference<>(worker);
    }

    @Override
    public void onTaskMovedToFront(ActivityManager.RunningTaskInfo info) {
        VDriveWorker w = worker.get();
        if (w != null && info != null) w.onTaskRaised(info, info.taskId);
    }

    /** Existing-task launches include ordinary new intents. Keep these separate from actual raises. */
    @Override
    public void onActivityRestartAttempt(ActivityManager.RunningTaskInfo info, boolean homeTaskVisible,
            boolean clearedTask, boolean wasVisible) {
        VDriveWorker w = worker.get();
        if (w != null && info != null)
            w.observeRestartAttempt(info, info.taskId, homeTaskVisible, clearedTask, wasVisible);
    }

    /** Older frameworks only call this form. */
    @Override
    public void onTaskMovedToFront(int taskId) {
        VDriveWorker w = worker.get();
        if (w != null) w.onTaskRaised(null, taskId);
    }
}
