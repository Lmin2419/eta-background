import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class SystemTasks42Test {
    public static class Stack {
        public int stackId = 17, displayId = 2;
        public Object topActivity = "com.demo.viewer", configuration = "fullscreen";
        public boolean visible = true;
        public String[] taskNames = {"com.demo.first/.Start", "com.demo.viewer/.Main"};
        public int[] taskIds = {301, 305};
    }

    @Test public void legacySnapshotPreservesBothChildrenButOnlyOneIsOnTop() throws Exception {
        List<SystemTasks.Row> rows = SystemTasks.flatten(Arrays.asList(new Stack()));
        assertEquals(2, rows.size());
        assertEquals(305, rows.get(0).taskId);
        assertTrue(rows.get(0).visible);
        assertEquals("com.demo.viewer", rows.get(0).topActivity);
        assertEquals(301, rows.get(1).taskId);
        assertEquals("com.demo.first", rows.get(1).baseActivity);
        assertNull(rows.get(1).topActivity);
        assertFalse(rows.get(1).visible);
        assertEquals(2, rows.get(1).displayId);
        assertThrows(IllegalStateException.class, () -> SystemTasks.movableStack(rows, 305));
    }

    @Test public void moveUsesStackNotTaskAndRefusesStaleTask() throws Exception {
        Stack stack = new Stack();
        stack.taskIds = new int[] {301};
        List<SystemTasks.Row> rows = SystemTasks.flatten(Arrays.asList(stack));
        assertEquals(17, SystemTasks.movableStack(rows, 301));
        assertThrows(IllegalStateException.class, () -> SystemTasks.movableStack(rows, 17));
        assertThrows(IllegalStateException.class, () -> SystemTasks.movableStack(null, 301));
        stack.taskIds = null;
        assertThrows(IllegalStateException.class, () -> SystemTasks.flatten(Arrays.asList(stack)));
    }

    @Test public void shellHasNoTrustedDisplayBeforeT() {
        for (int sdk = 30; sdk <= 36; sdk++) {
            assertEquals(sdk >= 33, SystemTasks.privilegedDisplay(sdk, true));
            assertTrue(SystemTasks.privilegedDisplay(sdk, false));
        }
    }
}
