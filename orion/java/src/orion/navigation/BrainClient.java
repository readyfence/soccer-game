package orion.navigation;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;

/**
 * Tiny TCP client that sends observations to the Python brain
 * and reads back action + reward JSON lines.
 *
 * Protocol (one JSON object per line):
 *   Java  -> {"type":"observation", ...}
 *   Python -> {"type":"action","command":"FORWARD","reward":-1.0,...}
 *
 * Also supports:
 *   {"type":"reset","episode":1}
 *   {"type":"shutdown"}
 */
public class BrainClient implements AutoCloseable {
    private final String host;
    private final int port;
    private Socket socket;
    private BufferedWriter out;
    private BufferedReader in;

    public BrainClient(String host, int port) {
        this.host = host;
        this.port = port;
    }

    public void connect() throws IOException {
        socket = new Socket();
        socket.connect(new InetSocketAddress(host, port), 5000);
        socket.setSoTimeout(10000);
        out = new BufferedWriter(new OutputStreamWriter(socket.getOutputStream(), StandardCharsets.UTF_8));
        in = new BufferedReader(new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8));
    }

    public boolean isConnected() {
        return socket != null && socket.isConnected() && !socket.isClosed();
    }

    public BrainReply sendObservation(
            int x,
            int y,
            char heading,
            int front,
            int left,
            int right,
            boolean atExit,
            boolean bumped,
            int step
    ) throws IOException {
        return sendObservation(x, y, heading, front, left, right, atExit, bumped, step, "default", 0, -1, -1, 0);
    }

    public BrainReply sendObservation(
            int x,
            int y,
            char heading,
            int front,
            int left,
            int right,
            boolean atExit,
            boolean bumped,
            int step,
            String levelName,
            int levelIndex
    ) throws IOException {
        return sendObservation(x, y, heading, front, left, right, atExit, bumped, step, levelName, levelIndex, -1, -1, 0);
    }

    public BrainReply sendObservation(
            int x,
            int y,
            char heading,
            int front,
            int left,
            int right,
            boolean atExit,
            boolean bumped,
            int step,
            String levelName,
            int levelIndex,
            int exitX,
            int exitY,
            int maxSteps
    ) throws IOException {
        return sendObservation(
                x, y, heading, front, left, right, atExit, bumped, step,
                levelName, levelIndex, exitX, exitY, maxSteps, false, 0
        );
    }

    public BrainReply sendObservation(
            int x,
            int y,
            char heading,
            int front,
            int left,
            int right,
            boolean atExit,
            boolean bumped,
            int step,
            String levelName,
            int levelIndex,
            int exitX,
            int exitY,
            int maxSteps,
            boolean onTrap,
            int shortest
    ) throws IOException {
        return sendObservation(
                x, y, heading, front, left, right, atExit, bumped, step,
                levelName, levelIndex, exitX, exitY, maxSteps, onTrap, shortest,
                null, null, null, null
        );
    }

    public BrainReply sendObservation(
            int x,
            int y,
            char heading,
            int front,
            int left,
            int right,
            boolean atExit,
            boolean bumped,
            int step,
            String levelName,
            int levelIndex,
            int exitX,
            int exitY,
            int maxSteps,
            boolean onTrap,
            int shortest,
            String landmarkId,
            String landmarkSignature,
            String landmarkSymbol,
            String landmarkColor
    ) throws IOException {
        return sendObservation(
                x, y, heading, front, left, right, atExit, bumped, step,
                levelName, levelIndex, exitX, exitY, maxSteps, onTrap, shortest,
                landmarkId, landmarkSignature, landmarkSymbol, landmarkColor,
                false, false, 0, 0, "[]", "[]"
        );
    }

    public BrainReply sendObservation(
            int x,
            int y,
            char heading,
            int front,
            int left,
            int right,
            boolean atExit,
            boolean bumped,
            int step,
            String levelName,
            int levelIndex,
            int exitX,
            int exitY,
            int maxSteps,
            boolean onTrap,
            int shortest,
            String landmarkId,
            String landmarkSignature,
            String landmarkSymbol,
            String landmarkColor,
            boolean itemHere,
            boolean itemAhead,
            int itemsCollected,
            int itemsTotal,
            String itemsJsonArray,
            String justPickedJsonArray
    ) throws IOException {
        StringBuilder json = new StringBuilder(768);
        json.append('{');
        json.append("\"type\":\"observation\",");
        json.append("\"x\":").append(x).append(',');
        json.append("\"y\":").append(y).append(',');
        json.append("\"heading\":\"").append(heading).append("\",");
        json.append("\"front\":").append(front).append(',');
        json.append("\"left\":").append(left).append(',');
        json.append("\"right\":").append(right).append(',');
        json.append("\"at_exit\":").append(atExit).append(',');
        json.append("\"bumped\":").append(bumped).append(',');
        json.append("\"on_trap\":").append(onTrap).append(',');
        json.append("\"step\":").append(step).append(',');
        json.append("\"level\":\"").append(escape(levelName)).append("\",");
        json.append("\"level_index\":").append(levelIndex).append(',');
        json.append("\"exit_x\":").append(exitX).append(',');
        json.append("\"exit_y\":").append(exitY).append(',');
        json.append("\"max_steps\":").append(maxSteps).append(',');
        json.append("\"shortest\":").append(shortest);
        if (landmarkSignature != null && !landmarkSignature.isBlank()) {
            json.append(',');
            json.append("\"landmark_id\":\"").append(escape(landmarkId == null ? "" : landmarkId)).append("\",");
            json.append("\"landmark_signature\":\"").append(escape(landmarkSignature)).append("\",");
            json.append("\"landmark_symbol\":\"").append(escape(landmarkSymbol == null ? "" : landmarkSymbol)).append("\",");
            json.append("\"landmark_color\":\"").append(escape(landmarkColor == null ? "" : landmarkColor)).append('"');
            json.append(",\"has_landmark\":true");
        } else {
            json.append(",\"has_landmark\":false");
        }
        json.append(",\"item_here\":").append(itemHere);
        json.append(",\"item_ahead\":").append(itemAhead);
        json.append(",\"items_collected\":").append(Math.max(0, itemsCollected));
        json.append(",\"items_total\":").append(Math.max(0, itemsTotal));
        json.append(",\"items_remaining\":").append(Math.max(0, itemsTotal - itemsCollected));
        json.append(",\"items\":").append(itemsJsonArray == null || itemsJsonArray.isBlank() ? "[]" : itemsJsonArray);
        json.append(",\"just_picked\":").append(
                justPickedJsonArray == null || justPickedJsonArray.isBlank() ? "[]" : justPickedJsonArray
        );
        json.append('}');
        return request(json.toString());
    }

    public BrainReply sendReset(int episode) throws IOException {
        return sendReset(episode, "default", 0, 0L, 0);
    }

    public BrainReply sendReset(int episode, String levelName, int levelIndex) throws IOException {
        return sendReset(episode, levelName, levelIndex, 0L, 0);
    }

    public BrainReply sendReset(
            int episode,
            String levelName,
            int levelIndex,
            long seed,
            int shortest
    ) throws IOException {
        String json = "{"
                + "\"type\":\"reset\","
                + "\"episode\":" + episode + ","
                + "\"level\":\"" + escape(levelName) + "\","
                + "\"level_index\":" + levelIndex + ","
                + "\"seed\":" + seed + ","
                + "\"shortest\":" + shortest
                + "}";
        return request(json);
    }

    private static String escape(String value) {
        if (value == null) {
            return "";
        }
        return value.replace("\\", "\\\\").replace("\"", "\\\"");
    }

    public void sendShutdown() {
        try {
            if (isConnected()) {
                writeLine("{\"type\":\"shutdown\"}");
            }
        } catch (IOException ignored) {
            // Best-effort shutdown signal.
        }
    }

    private BrainReply request(String json) throws IOException {
        writeLine(json);
        String line = in.readLine();
        if (line == null) {
            throw new IOException("Python brain closed the connection");
        }
        return BrainReply.parse(line);
    }

    private void writeLine(String json) throws IOException {
        out.write(json);
        out.write('\n');
        out.flush();
    }

    @Override
    public void close() {
        sendShutdown();
        try {
            if (in != null) {
                in.close();
            }
        } catch (IOException ignored) {
        }
        try {
            if (out != null) {
                out.close();
            }
        } catch (IOException ignored) {
        }
        try {
            if (socket != null) {
                socket.close();
            }
        } catch (IOException ignored) {
        }
    }

    /**
     * Parsed reply from Python.
     * Unknown fields are ignored so beginners can extend the protocol safely.
     */
    public static class BrainReply {
        public final String type;
        public final String command;
        public final double reward;
        public final double totalReward;
        public final boolean done;
        public final String message;
        public final double epsilon;
        public final int qStates;
        public final int updates;
        public final String learning;
        public final double lifetimeReward;
        public final int completions;
        public final int schoolScore;
        public final int gradeBase;
        public final int gradeRevisit;
        public final int gradeTraps;
        public final int gradeDeadEnd;
        public final int wastedRevisits;
        public final int trapHits;
        public final int deadEndReentries;
        public final int itemsCollected;
        public final int itemsTotal;
        public final int gradeItemBonus;
        public final int gradeItemMiss;

        public BrainReply(
                String type,
                String command,
                double reward,
                double totalReward,
                boolean done,
                String message,
                double epsilon,
                int qStates,
                int updates,
                String learning,
                double lifetimeReward,
                int completions,
                int schoolScore,
                int gradeBase,
                int gradeRevisit,
                int gradeTraps,
                int gradeDeadEnd,
                int wastedRevisits,
                int trapHits,
                int deadEndReentries,
                int itemsCollected,
                int itemsTotal,
                int gradeItemBonus,
                int gradeItemMiss
        ) {
            this.type = type;
            this.command = command;
            this.reward = reward;
            this.totalReward = totalReward;
            this.done = done;
            this.message = message;
            this.epsilon = epsilon;
            this.qStates = qStates;
            this.updates = updates;
            this.learning = learning;
            this.lifetimeReward = lifetimeReward;
            this.completions = completions;
            this.schoolScore = schoolScore;
            this.gradeBase = gradeBase;
            this.gradeRevisit = gradeRevisit;
            this.gradeTraps = gradeTraps;
            this.gradeDeadEnd = gradeDeadEnd;
            this.wastedRevisits = wastedRevisits;
            this.trapHits = trapHits;
            this.deadEndReentries = deadEndReentries;
            this.itemsCollected = itemsCollected;
            this.itemsTotal = itemsTotal;
            this.gradeItemBonus = gradeItemBonus;
            this.gradeItemMiss = gradeItemMiss;
        }

        public static BrainReply parse(String json) {
            String type = extractString(json, "type", "action");
            String command = extractString(json, "command", "STOP");
            double reward = extractDouble(json, "reward", 0.0);
            double totalReward = extractDouble(json, "total_reward", 0.0);
            boolean done = extractBoolean(json, "done", false);
            String message = extractString(json, "message", "");
            double epsilon = extractDouble(json, "epsilon", 0.0);
            int qStates = (int) extractDouble(json, "q_states", 0.0);
            int updates = (int) extractDouble(json, "updates", 0.0);
            String learning = extractString(json, "learning", "q_learning");
            double lifetimeReward = extractDouble(json, "lifetime_reward", 0.0);
            int completions = (int) extractDouble(json, "completions", 0.0);
            int schoolScore = (int) extractDouble(json, "school_score", -1.0);
            int gradeBase = (int) extractNestedDouble(json, "grade", "base", -1.0);
            int gradeRevisit = (int) extractNestedDouble(json, "grade", "revisit_penalty", 0.0);
            int gradeTraps = (int) extractNestedDouble(json, "grade", "trap_hits", 0.0);
            int gradeDeadEnd = (int) extractNestedDouble(json, "grade", "dead_end_reentries", 0.0);
            int gradeItemsCollected = (int) extractNestedDouble(json, "grade", "items_collected", -1.0);
            int gradeItemsTotal = (int) extractNestedDouble(json, "grade", "items_total", -1.0);
            int gradeItemBonus = (int) extractNestedDouble(json, "grade", "item_bonus", 0.0);
            int gradeItemMiss = (int) extractNestedDouble(json, "grade", "item_miss_penalty", 0.0);
            int wastedRevisits = (int) extractDouble(json, "wasted_revisits", 0.0);
            int trapHits = (int) extractDouble(json, "trap_hits", 0.0);
            int deadEndReentries = (int) extractDouble(json, "dead_end_reentries", 0.0);
            int itemsCollected = (int) extractDouble(json, "items_collected", gradeItemsCollected);
            int itemsTotal = (int) extractDouble(json, "items_total", gradeItemsTotal);
            return new BrainReply(
                    type, command, reward, totalReward, done, message,
                    epsilon, qStates, updates, learning, lifetimeReward, completions,
                    schoolScore, gradeBase, gradeRevisit, gradeTraps, gradeDeadEnd,
                    wastedRevisits, trapHits, deadEndReentries,
                    itemsCollected, itemsTotal, gradeItemBonus, gradeItemMiss
            );
        }

        private static double extractNestedDouble(String json, String objectKey, String field, double fallback) {
            String needle = "\"" + objectKey + "\"";
            int keyIndex = json.indexOf(needle);
            if (keyIndex < 0) {
                return fallback;
            }
            int brace = json.indexOf('{', keyIndex + needle.length());
            if (brace < 0) {
                return fallback;
            }
            int depth = 0;
            int end = brace;
            for (int i = brace; i < json.length(); i++) {
                char c = json.charAt(i);
                if (c == '{') {
                    depth++;
                } else if (c == '}') {
                    depth--;
                    if (depth == 0) {
                        end = i + 1;
                        break;
                    }
                }
            }
            return extractDouble(json.substring(brace, end), field, fallback);
        }

        private static String extractString(String json, String key, String fallback) {
            String needle = "\"" + key + "\"";
            int keyIndex = json.indexOf(needle);
            if (keyIndex < 0) {
                return fallback;
            }
            int colon = json.indexOf(':', keyIndex + needle.length());
            if (colon < 0) {
                return fallback;
            }
            int firstQuote = json.indexOf('"', colon + 1);
            if (firstQuote < 0) {
                return fallback;
            }
            int secondQuote = json.indexOf('"', firstQuote + 1);
            if (secondQuote < 0) {
                return fallback;
            }
            return json.substring(firstQuote + 1, secondQuote);
        }

        private static double extractDouble(String json, String key, double fallback) {
            String needle = "\"" + key + "\"";
            int keyIndex = json.indexOf(needle);
            if (keyIndex < 0) {
                return fallback;
            }
            int colon = json.indexOf(':', keyIndex + needle.length());
            if (colon < 0) {
                return fallback;
            }
            int i = colon + 1;
            while (i < json.length() && Character.isWhitespace(json.charAt(i))) {
                i++;
            }
            int j = i;
            while (j < json.length()) {
                char c = json.charAt(j);
                if ((c >= '0' && c <= '9') || c == '-' || c == '+' || c == '.' || c == 'e' || c == 'E') {
                    j++;
                } else {
                    break;
                }
            }
            if (j <= i) {
                return fallback;
            }
            try {
                return Double.parseDouble(json.substring(i, j));
            } catch (NumberFormatException e) {
                return fallback;
            }
        }

        private static boolean extractBoolean(String json, String key, boolean fallback) {
            String needle = "\"" + key + "\"";
            int keyIndex = json.indexOf(needle);
            if (keyIndex < 0) {
                return fallback;
            }
            int colon = json.indexOf(':', keyIndex + needle.length());
            if (colon < 0) {
                return fallback;
            }
            String rest = json.substring(colon + 1).trim();
            if (rest.startsWith("true")) {
                return true;
            }
            if (rest.startsWith("false")) {
                return false;
            }
            return fallback;
        }
    }
}
