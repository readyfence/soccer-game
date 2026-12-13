package orion.mission;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import orion.mapping.OccupancyMap;
import orion.maze.Maze;
import orion.robot.Robot;

/**
 * Writes a compact JSON snapshot of the live maze for dashboards / canvas.
 *
 * Includes true layout, robot pose, occupancy (explored) cells, and visit trail.
 * Path defaults to /tmp/orion-live-maze.json (override with ORION_LIVE_MAZE).
 */
public final class LiveMazeSnapshot {
    private final Path path;
    private final List<int[]> trail = new ArrayList<>();
    private int lastEpisode = -1;

    public LiveMazeSnapshot() {
        String env = System.getenv("ORION_LIVE_MAZE");
        this.path = Path.of(env == null || env.isBlank() ? "/tmp/orion-live-maze.json" : env);
    }

    public LiveMazeSnapshot(Path path) {
        this.path = path;
    }

    public void beginEpisode(int episode) {
        if (episode != lastEpisode) {
            trail.clear();
            lastEpisode = episode;
        }
    }

    public void write(
            Maze maze,
            Robot robot,
            OccupancyMap map,
            String levelName,
            int episode,
            int step,
            String command
    ) {
        write(maze, robot, map, levelName, 0L, episode, step, command);
    }

    public void write(
            Maze maze,
            Robot robot,
            OccupancyMap map,
            String levelName,
            long seed,
            int episode,
            int step,
            String command
    ) {
        beginEpisode(episode);
        trail.add(new int[] {robot.getX(), robot.getY()});
        // Cap trail length so the JSON stays small on long episodes.
        while (trail.size() > 400) {
            trail.remove(0);
        }

        StringBuilder json = new StringBuilder(2048);
        json.append('{');
        appendString(json, "level", levelName == null ? "?" : levelName);
        json.append(',');
        json.append("\"seed\":").append(seed).append(',');
        json.append("\"episode\":").append(episode).append(',');
        json.append("\"step\":").append(step).append(',');
        appendString(json, "command", command == null ? "" : command);
        json.append(',');
        json.append("\"width\":").append(maze.getWidth()).append(',');
        json.append("\"height\":").append(maze.getHeight()).append(',');
        json.append("\"start\":[").append(maze.getStartX()).append(',').append(maze.getStartY()).append("],");
        json.append("\"exit\":[").append(maze.getExitX()).append(',').append(maze.getExitY()).append("],");
        json.append("\"robot\":{");
        json.append("\"x\":").append(robot.getX()).append(',');
        json.append("\"y\":").append(robot.getY()).append(',');
        appendString(json, "heading", String.valueOf(robot.getHeading()));
        json.append("},");

        json.append("\"grid\":[");
        for (int y = 0; y < maze.getHeight(); y++) {
            if (y > 0) {
                json.append(',');
            }
            json.append('"');
            for (int x = 0; x < maze.getWidth(); x++) {
                if (maze.isWall(x, y)) {
                    json.append('#');
                } else if (maze.isExit(x, y)) {
                    json.append('E');
                } else if (x == maze.getStartX() && y == maze.getStartY()) {
                    json.append('S');
                } else {
                    json.append('.');
                }
            }
            json.append('"');
        }
        json.append("],");

        json.append("\"explored\":[");
        boolean firstExplored = true;
        for (int y = 0; y < map.getHeight(); y++) {
            for (int x = 0; x < map.getWidth(); x++) {
                OccupancyMap.CellState state = map.get(x, y);
                if (state == OccupancyMap.CellState.UNKNOWN) {
                    continue;
                }
                if (!firstExplored) {
                    json.append(',');
                }
                firstExplored = false;
                json.append('[').append(x).append(',').append(y).append(",\"");
                json.append(state.name()).append("\"]");
            }
        }
        json.append("],");

        json.append("\"visited\":[");
        boolean firstVisited = true;
        for (int y = 0; y < map.getHeight(); y++) {
            for (int x = 0; x < map.getWidth(); x++) {
                if (!map.wasVisited(x, y)) {
                    continue;
                }
                if (!firstVisited) {
                    json.append(',');
                }
                firstVisited = false;
                json.append('[').append(x).append(',').append(y).append(']');
            }
        }
        json.append("],");

        json.append("\"trail\":[");
        for (int i = 0; i < trail.size(); i++) {
            if (i > 0) {
                json.append(',');
            }
            int[] p = trail.get(i);
            json.append('[').append(p[0]).append(',').append(p[1]).append(']');
        }
        json.append("]}");

        try {
            Files.writeString(path, json.toString(), StandardCharsets.UTF_8);
        } catch (IOException ignored) {
            // Snapshot is best-effort — never interrupt the forever training loop.
        }
    }

    private static void appendString(StringBuilder json, String key, String value) {
        json.append('"').append(key).append("\":\"");
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            if (c == '"' || c == '\\') {
                json.append('\\');
            }
            json.append(c);
        }
        json.append('"');
    }
}
