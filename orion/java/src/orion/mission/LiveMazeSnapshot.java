package orion.mission;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import orion.mapping.OccupancyMap;
import orion.maze.DebrisItem;
import orion.maze.Landmark;
import orion.maze.Maze;
import orion.maze.RunGrade;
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
        write(maze, robot, map, levelName, 0L, episode, step, command, null);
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
        write(maze, robot, map, levelName, seed, episode, step, command, null);
    }

    public void write(
            Maze maze,
            Robot robot,
            OccupancyMap map,
            String levelName,
            long seed,
            int episode,
            int step,
            String command,
            RunGrade grade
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
        json.append("\"shortest\":").append(maze.shortestPathLength()).append(',');
        json.append("\"robot\":{");
        json.append("\"x\":").append(robot.getX()).append(',');
        json.append("\"y\":").append(robot.getY()).append(',');
        appendString(json, "heading", String.valueOf(robot.getHeading()));
        json.append("},");

        if (grade != null) {
            json.append("\"grade\":{");
            json.append("\"score\":").append(grade.score).append(',');
            json.append("\"base\":").append(grade.base).append(',');
            json.append("\"revisit_penalty\":").append(grade.revisitPenalty).append(',');
            json.append("\"trap_hits\":").append(grade.trapHits).append(',');
            json.append("\"trap_penalty\":").append(grade.trapPenalty).append(',');
            json.append("\"dead_end_reentries\":").append(grade.deadEndReentries).append(',');
            json.append("\"dead_end_penalty\":").append(grade.deadEndPenalty).append(',');
            json.append("\"items_collected\":").append(grade.itemsCollected).append(',');
            json.append("\"items_total\":").append(grade.itemsTotal).append(',');
            json.append("\"item_bonus\":").append(grade.itemBonus).append(',');
            json.append("\"item_miss_penalty\":").append(grade.itemMissPenalty).append(',');
            json.append("\"steps\":").append(grade.steps).append(',');
            json.append("\"shortest\":").append(grade.shortest).append(',');
            json.append("\"wasted_revisits\":").append(grade.wastedRevisits);
            json.append("},");
        }

        int itemsCollected = 0;
        int itemsTotal = maze.debrisCount();
        json.append("\"items\":[");
        boolean firstItem = true;
        for (DebrisItem item : maze.allDebris()) {
            if (!firstItem) {
                json.append(',');
            }
            firstItem = false;
            if (item.isCollected()) {
                itemsCollected += 1;
            }
            json.append('{');
            appendString(json, "id", item.id);
            json.append(',');
            appendString(json, "kind", item.kind);
            json.append(',');
            json.append("\"x\":").append(item.x).append(',');
            json.append("\"y\":").append(item.y).append(',');
            json.append("\"collected\":").append(item.isCollected());
            json.append('}');
        }
        json.append("],");
        json.append("\"items_collected\":").append(itemsCollected).append(',');
        json.append("\"items_total\":").append(itemsTotal).append(',');

        json.append("\"landmarks\":[");
        boolean firstLandmark = true;
        for (Landmark mark : maze.allLandmarks()) {
            if (!firstLandmark) {
                json.append(',');
            }
            firstLandmark = false;
            json.append('{');
            appendString(json, "id", mark.id);
            json.append(',');
            appendString(json, "symbol", mark.symbol);
            json.append(',');
            appendString(json, "color", mark.color);
            json.append(',');
            appendString(json, "signature", mark.signature);
            json.append(',');
            json.append("\"x\":").append(mark.x).append(',');
            json.append("\"y\":").append(mark.y);
            json.append('}');
        }
        json.append("],");

        json.append("\"traps\":[");
        boolean firstTrap = true;
        for (int y = 0; y < maze.getHeight(); y++) {
            for (int x = 0; x < maze.getWidth(); x++) {
                if (!maze.isTrap(x, y)) {
                    continue;
                }
                if (!firstTrap) {
                    json.append(',');
                }
                firstTrap = false;
                json.append('[').append(x).append(',').append(y).append(']');
            }
        }
        json.append("],");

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
                } else if (maze.isTrap(x, y)) {
                    json.append('T');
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
