import java.util.LinkedHashMap;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Parse only the capabilities listed by getevent -p, never its live event stream. */
final class PowerKeySources {
    private static final Pattern DEVICE = Pattern.compile("^add device [0-9]+: (/dev/input/event[0-9]+)$");
    private static final Pattern KEY = Pattern.compile("^KEY\\s*\\(0001\\):\\s*(.*)$");
    private static final Pattern FLAGS = Pattern.compile("([0-9a-fA-F]{4}\\*?\\s*)+");

    // true = power-capable, false = volume-only (needed for two-button chords)
    static Map<String, Boolean> parse(String description) {
        Map<String, Boolean> result = new LinkedHashMap<>();
        String path = null;
        boolean keys = false;
        for (String line : description.split("\n")) {
            line = line.trim();
            Matcher device = DEVICE.matcher(line);
            if (device.matches()) {
                path = device.group(1);
                keys = false;
                continue;
            }
            Matcher header = KEY.matcher(line);
            if (header.matches()) {
                keys = true;
                line = header.group(1);
            } else if (!FLAGS.matcher(line).matches()) keys = false;
            if (keys && path != null) for (String key : line.split("\\s+")) {
                switch (key.replace("*", "")) {
                    case "0074": result.put(path, true); break;
                    case "0072":
                    case "0073": if (!result.containsKey(path)) result.put(path, false); break;
                }
            }
        }
        return result;
    }
}
