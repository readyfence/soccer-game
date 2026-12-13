package orion.mission;

import java.util.HashMap;
import java.util.Map;

import orion.dashboard.Dashboard;
import orion.dashboard.TerminalDotView;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import orion.hardware.CameraDriver;
import orion.hardware.DistanceSensorDriver;
import orion.hardware.VacuumDriver;
import orion.maze.Curriculum;
import orion.maze.Maze;
import orion.maze.RunGrade;
import orion.navigation.BrainClient;

/**
 * MissionControl is the "conductor".
 *
 * Supports a single maze or a curriculum that gets harder after ORION
 * masters the current level (fast exits in a row).
 */
public class MissionControl {
    private final World world;
    private final BrainClient brain;
    private final Dashboard dashboard;
    private final TerminalDotView terminalDot;
    private final Curriculum curriculum;
    private final boolean useCurriculum;
    private final int maxSteps;
    private final int stepDelayMs;
    private final LiveMazeSnapshot liveSnapshot;

    private volatile boolean running;
    private volatile boolean pauseRequested;

    public MissionControl(
            World world,
            BrainClient brain,
            Dashboard dashboard,
            TerminalDotView terminalDot,
            Curriculum curriculum,
            boolean useCurriculum,
            int maxSteps,
            int stepDelayMs
    ) {
        this.world = world;
        this.brain = brain;
        this.dashboard = dashboard;
        this.terminalDot = terminalDot != null ? terminalDot : new TerminalDotView(false);
        this.curriculum = curriculum;
        this.useCurriculum = useCurriculum;
        this.maxSteps = maxSteps;
        this.stepDelayMs = stepDelayMs;
        this.liveSnapshot = new LiveMazeSnapshot();
    }

    public void requestPauseToggle() {
        pauseRequested = !pauseRequested;
        dashboard.setStatus(pauseRequested ? "Paused" : "Running");
    }

    public void stop() {
        running = false;
    }

    /**
     * Run training episodes.
     *
     * @param episodeCount how many episodes to run; use {@code <= 0} for forever
     *                     (until {@link #stop()} is called)
     */
    public void runEpisodes(int episodeCount) throws Exception {
        running = true;
        boolean forever = episodeCount <= 0;
        dashboard.setLevelInfo(
                world.getLevel().getDisplayName(),
                curriculum != null ? curriculum.statusLine() : ""
        );
        if (forever) {
            System.out.println("[mission] Forever mode — will keep running until Stop.");
            dashboard.appendLog("Forever mode — keeps running until Stop");
            dashboard.setStatus("Running forever");
        }
        for (int episode = 1; running && (forever || episode <= episodeCount); episode++) {
            EpisodeResult result = runOneEpisode(episode);
            if (result.reachedExit) {
                RunGrade grade = result.grade;
                String clearMsg = "ORION GOT THROUGH OK — episode " + episode
                        + " | level " + world.getLevel().getName()
                        + " | seed " + world.getLevel().getSeed()
                        + " | " + result.steps + " steps"
                        + (grade != null ? " | " + grade.logLine() : "");
                System.out.println("*** " + clearMsg + " ***");
                dashboard.appendLog(clearMsg);
                dashboard.setStatus(grade != null ? ("GOT THROUGH · " + grade.score + "/100") : "GOT THROUGH OK");
            } else if (useCurriculum) {
                System.out.println(
                        "[mission] Episode " + episode + ": did NOT reach exit — "
                                + "stay on " + world.getLevel().getDisplayName()
                                + " until it gets through."
                );
                dashboard.appendLog("No exit yet — keep practicing " + world.getLevel().getDisplayName());
            }
            if (useCurriculum && curriculum != null) {
                boolean advanced = curriculum.recordEpisode(result.reachedExit, result.steps);
                dashboard.setLevelInfo(world.getLevel().getDisplayName(), curriculum.statusLine());
                if (advanced) {
                    // Happens on the first successful exit — immediately make it harder (fresh layout).
                    world.load(curriculum.current());
                    dashboard.appendLog("Solved it! HARDER NOW → " + world.getLevel().getDisplayName());
                    dashboard.appendLog(curriculum.statusLine());
                    dashboard.setLevelInfo(world.getLevel().getDisplayName(), curriculum.statusLine());
                    System.out.println(
                            "[mission] Solved it! HARDER NOW → " + world.getLevel().getDisplayName()
                    );
                    System.out.println("[mission] " + curriculum.statusLine());
                    world.getMaze().printToTerminal();
                    System.out.println();
                } else if (curriculum.isComplete()) {
                    // Do NOT drop back to easy level-1 — jump to the hard tier with new seeds.
                    curriculum.resetToHardPractice();
                    world.load(curriculum.current());
                    dashboard.appendLog("Hardest maze solved — hard-tier restart at "
                            + world.getLevel().getDisplayName());
                    dashboard.setLevelInfo(world.getLevel().getDisplayName(), curriculum.statusLine());
                    dashboard.setStatus("Hard-tier restart");
                    System.out.println(
                            "[mission] Hardest maze solved — hard-tier restart at "
                                    + world.getLevel().getDisplayName()
                                    + " (fresh layouts, skipping easy mazes)"
                    );
                    System.out.println("[mission] " + curriculum.statusLine());
                    world.getMaze().printToTerminal();
                    System.out.println();
                }
            }
            if (forever && episode % 50 == 0) {
                System.out.println("[mission] Still running — episode " + episode + " (forever mode)");
            }
        }
        if (running) {
            dashboard.setStatus("Training finished");
        } else {
            dashboard.setStatus("Stopped");
        }
    }

    private EpisodeResult runOneEpisode(int episode) throws Exception {
        world.resetRobotToStart();
        world.getMap().reset();
        world.getMap().markRobotCell(world.getRobot(), world.getMaze());
        world.getMap().updateFromSensors(world.getRobot(), world.getSensors());

        String levelName = world.getLevel().getName();
        long levelSeed = world.getLevel().getSeed();
        int levelIndex = world.getLevel().getIndex();
        int shortest = world.getMaze().shortestPathLength();
        VacuumDriver vacuum = world.getVacuum();

        Map<Long, Integer> visitCounts = new HashMap<>();
        int wastedRevisits = 0;
        int trapHits = 0;
        int prevX = -1;
        int prevY = -1;
        List<VacuumDriver.Pickup> pendingPickups = new ArrayList<>();
        // Mark start cell as visited once.
        visitCounts.put(cellKey(world.getRobot().getX(), world.getRobot().getY()), 1);
        // Auto-scoop crumbs under the start cell (rare, but keep behavior consistent).
        vacuum.suckHere().ifPresent(pendingPickups::add);

        BrainClient.BrainReply resetReply = brain.sendReset(
                episode, levelName, levelIndex, levelSeed, shortest
        );
        dashboard.beginEpisode(episode, resetReply.message);
        dashboard.refresh(
                world.getMaze(), world.getRobot(), world.getMap(), 0, 0.0,
                "Episode " + episode + " started",
                resetReply.epsilon, resetReply.qStates, resetReply.updates,
                resetReply.lifetimeReward, resetReply.completions
        );
        terminalDot.showFrame(world.getMaze(), world.getRobot(), episode, 0, "START");
        liveSnapshot.write(
                world.getMaze(), world.getRobot(), world.getMap(),
                levelName, levelSeed, episode, 0, "START", null
        );

        boolean bumped = false;
        boolean reachedExit = false;
        int finishedSteps = 0;
        RunGrade grade = null;
        for (int step = 1; step <= maxSteps && running; step++) {
            while (pauseRequested && running) {
                sleepQuietly(50);
            }
            if (!running) {
                break;
            }

            DistanceSensorDriver.SensorReading reading = world.getSensors().readAll();
            int rx = world.getRobot().getX();
            int ry = world.getRobot().getY();
            boolean atExit = world.getMaze().isExit(rx, ry);
            boolean onTrap = world.getMaze().isTrap(rx, ry);
            Optional<CameraDriver.LandmarkPhoto> photo = world.getCamera().look();
            String landmarkId = photo.map(CameraDriver.LandmarkPhoto::id).orElse(null);
            String landmarkSig = photo.map(CameraDriver.LandmarkPhoto::signature).orElse(null);
            String landmarkSymbol = photo.map(CameraDriver.LandmarkPhoto::symbol).orElse(null);
            String landmarkColor = photo.map(CameraDriver.LandmarkPhoto::color).orElse(null);

            ItemSense sense = senseItems(vacuum, rx, ry, world.getRobot().getHeading());
            String justPickedJson = pickupsToJson(pendingPickups);
            pendingPickups.clear();

            BrainClient.BrainReply reply = brain.sendObservation(
                    rx, ry, world.getRobot().getHeading(),
                    reading.front(), reading.left(), reading.right(),
                    atExit, bumped, step,
                    levelName, levelIndex,
                    world.getMaze().getExitX(), world.getMaze().getExitY(),
                    maxSteps, onTrap, shortest,
                    landmarkId, landmarkSig, landmarkSymbol, landmarkColor,
                    sense.itemHere, sense.itemAhead,
                    vacuum.collectedCount(), vacuum.totalCount(),
                    sense.itemsJson, justPickedJson
            );
            String command = reply.command == null ? "STOP" : reply.command.toUpperCase();
            if (reply.done || "STOP".equals(command)) {
                reachedExit = world.getMaze().isExit(rx, ry);
                finishedSteps = step;
                if (reachedExit) {
                    int deadEnds = Math.max(0, reply.deadEndReentries);
                    grade = gradeFromReplyOrLocal(
                            reply, finishedSteps, shortest, wastedRevisits, trapHits, deadEnds, vacuum
                    );
                }
                dashboard.refresh(
                        world.getMaze(), world.getRobot(), world.getMap(), step, reply.totalReward, command,
                        reply.epsilon, reply.qStates, reply.updates, reply.lifetimeReward, reply.completions
                );
                dashboard.recordReward(reply.reward);
                dashboard.endEpisode(episode, step, reply.totalReward, reachedExit, reply.lifetimeReward, reply.completions);
                terminalDot.showFrame(world.getMaze(), world.getRobot(), episode, step, command);
                liveSnapshot.write(
                        world.getMaze(), world.getRobot(), world.getMap(),
                        levelName, levelSeed, episode, step, command, grade
                );
                terminalDot.showDone(reachedExit, step);
                break;
            }

            prevX = rx;
            prevY = ry;
            if ("VACUUM".equals(command)) {
                vacuum.suckFacing().ifPresent(pendingPickups::add);
                bumped = false;
            } else {
                world.getMotors().apply(command);
                bumped = world.getMotors().wasLastMoveBlocked();
            }

            int nx = world.getRobot().getX();
            int ny = world.getRobot().getY();
            if (!bumped && (nx != prevX || ny != prevY)) {
                long key = cellKey(nx, ny);
                int count = visitCounts.getOrDefault(key, 0) + 1;
                visitCounts.put(key, count);
                if (count > 1) {
                    // Tentative local count; brain's dead-end-aware wasted_revisits overrides below.
                    wastedRevisits += 1;
                }
                if (world.getMaze().isTrap(nx, ny)) {
                    trapHits += 1;
                }
                // Stepping onto a crumb auto-scoops it (vacuum-underfoot).
                vacuum.suckHere().ifPresent(pendingPickups::add);
            }

            // Prefer brain-reported counters when present (more accurate dead-end aware).
            if (reply.wastedRevisits > 0) {
                wastedRevisits = reply.wastedRevisits;
            }
            if (reply.trapHits > 0) {
                trapHits = reply.trapHits;
            }

            world.getMap().markRobotCell(world.getRobot(), world.getMaze());
            world.getMap().updateFromSensors(world.getRobot(), world.getSensors());

            dashboard.refresh(
                    world.getMaze(), world.getRobot(), world.getMap(), step, reply.totalReward, command,
                    reply.epsilon, reply.qStates, reply.updates, reply.lifetimeReward, reply.completions
            );
            dashboard.recordReward(reply.reward);
            terminalDot.showFrame(world.getMaze(), world.getRobot(), episode, step, command);
            liveSnapshot.write(
                    world.getMaze(), world.getRobot(), world.getMap(),
                    levelName, levelSeed, episode, step, command, null
            );

            // Landing on the exit finishes when the brain STOPs (v5-no-items: no vacuum chore).
            if (world.getMaze().isExit(world.getRobot().getX(), world.getRobot().getY())
                    && vacuum.remaining().isEmpty()) {
                DistanceSensorDriver.SensorReading finalReading = world.getSensors().readAll();
                boolean exitTrap = world.getMaze().isTrap(
                        world.getRobot().getX(), world.getRobot().getY()
                );
                Optional<CameraDriver.LandmarkPhoto> exitPhoto = world.getCamera().look();
                ItemSense exitSense = senseItems(
                        vacuum, world.getRobot().getX(), world.getRobot().getY(),
                        world.getRobot().getHeading()
                );
                String exitPicked = pickupsToJson(pendingPickups);
                pendingPickups.clear();
                BrainClient.BrainReply finalReply = brain.sendObservation(
                        world.getRobot().getX(),
                        world.getRobot().getY(),
                        world.getRobot().getHeading(),
                        finalReading.front(),
                        finalReading.left(),
                        finalReading.right(),
                        true,
                        bumped,
                        step,
                        levelName,
                        levelIndex,
                        world.getMaze().getExitX(),
                        world.getMaze().getExitY(),
                        maxSteps,
                        exitTrap,
                        shortest,
                        exitPhoto.map(CameraDriver.LandmarkPhoto::id).orElse(null),
                        exitPhoto.map(CameraDriver.LandmarkPhoto::signature).orElse(null),
                        exitPhoto.map(CameraDriver.LandmarkPhoto::symbol).orElse(null),
                        exitPhoto.map(CameraDriver.LandmarkPhoto::color).orElse(null),
                        exitSense.itemHere, exitSense.itemAhead,
                        vacuum.collectedCount(), vacuum.totalCount(),
                        exitSense.itemsJson, exitPicked
                );
                if (finalReply.done || "STOP".equalsIgnoreCase(
                        finalReply.command == null ? "STOP" : finalReply.command
                )) {
                    if (finalReply.wastedRevisits > 0) {
                        wastedRevisits = finalReply.wastedRevisits;
                    }
                    if (finalReply.trapHits > 0) {
                        trapHits = finalReply.trapHits;
                    }
                    int deadEndReentries = Math.max(0, finalReply.deadEndReentries);
                    reachedExit = true;
                    finishedSteps = step;
                    grade = gradeFromReplyOrLocal(
                            finalReply, finishedSteps, shortest, wastedRevisits, trapHits,
                            deadEndReentries, vacuum
                    );
                    dashboard.refresh(
                            world.getMaze(), world.getRobot(), world.getMap(), step, finalReply.totalReward, "STOP",
                            finalReply.epsilon, finalReply.qStates, finalReply.updates,
                            finalReply.lifetimeReward, finalReply.completions
                    );
                    dashboard.recordReward(finalReply.reward);
                    dashboard.endEpisode(
                            episode, step, finalReply.totalReward, true,
                            finalReply.lifetimeReward, finalReply.completions
                    );
                    terminalDot.showFrame(world.getMaze(), world.getRobot(), episode, step, "EXIT");
                    liveSnapshot.write(
                            world.getMaze(), world.getRobot(), world.getMap(),
                            levelName, levelSeed, episode, step, "EXIT", grade
                    );
                    terminalDot.showDone(true, step);
                    break;
                }
            }

            if (step == maxSteps) {
                finishedSteps = step;
                dashboard.endEpisode(
                        episode, step, reply.totalReward, false,
                        reply.lifetimeReward, reply.completions
                );
                terminalDot.showDone(false, step);
            }

            sleepQuietly(stepDelayMs);
        }

        return new EpisodeResult(reachedExit, finishedSteps, grade);
    }

    private static RunGrade gradeFromReplyOrLocal(
            BrainClient.BrainReply reply,
            int steps,
            int shortest,
            int wastedRevisits,
            int trapHits,
            int deadEnds,
            VacuumDriver vacuum
    ) {
        int collected = vacuum.collectedCount();
        int total = vacuum.totalCount();
        if (reply.itemsCollected >= 0) {
            collected = Math.max(collected, reply.itemsCollected);
        }
        if (reply.itemsTotal >= 0) {
            total = Math.max(total, reply.itemsTotal);
        }
        if (reply.schoolScore >= 0 && reply.gradeBase >= 0) {
            return new RunGrade(
                    reply.gradeBase,
                    reply.gradeRevisit,
                    reply.gradeTraps,
                    reply.gradeDeadEnd,
                    collected,
                    total,
                    reply.schoolScore,
                    steps,
                    shortest,
                    wastedRevisits
            );
        }
        return RunGrade.grade(steps, shortest, wastedRevisits, trapHits, deadEnds, collected, total);
    }

    private static ItemSense senseItems(VacuumDriver vacuum, int x, int y, char heading) {
        boolean itemHere = false;
        boolean itemAhead = false;
        int[] ahead = aheadCell(x, y, heading);
        StringBuilder items = new StringBuilder("[");
        boolean first = true;
        for (VacuumDriver.DebrisView view : vacuum.all()) {
            if (!first) {
                items.append(',');
            }
            first = false;
            items.append('{');
            appendJsonString(items, "id", view.id());
            items.append(',');
            appendJsonString(items, "kind", view.kind());
            items.append(',');
            items.append("\"x\":").append(view.x()).append(',');
            items.append("\"y\":").append(view.y()).append(',');
            items.append("\"collected\":").append(view.collected());
            items.append('}');
            if (!view.collected()) {
                if (view.x() == x && view.y() == y) {
                    itemHere = true;
                }
                if (view.x() == ahead[0] && view.y() == ahead[1]) {
                    itemAhead = true;
                }
            }
        }
        items.append(']');
        return new ItemSense(itemHere, itemAhead, items.toString());
    }

    private static String pickupsToJson(List<VacuumDriver.Pickup> pickups) {
        StringBuilder json = new StringBuilder("[");
        for (int i = 0; i < pickups.size(); i++) {
            if (i > 0) {
                json.append(',');
            }
            VacuumDriver.Pickup p = pickups.get(i);
            json.append('{');
            appendJsonString(json, "id", p.id());
            json.append(',');
            appendJsonString(json, "kind", p.kind());
            json.append(',');
            json.append("\"x\":").append(p.x()).append(',');
            json.append("\"y\":").append(p.y());
            json.append('}');
        }
        json.append(']');
        return json.toString();
    }

    private static void appendJsonString(StringBuilder json, String key, String value) {
        json.append('"').append(key).append("\":\"");
        if (value != null) {
            for (int i = 0; i < value.length(); i++) {
                char c = value.charAt(i);
                if (c == '"' || c == '\\') {
                    json.append('\\');
                }
                json.append(c);
            }
        }
        json.append('"');
    }

    private static int[] aheadCell(int x, int y, char heading) {
        return switch (heading) {
            case 'N' -> new int[] {x, y - 1};
            case 'E' -> new int[] {x + 1, y};
            case 'S' -> new int[] {x, y + 1};
            case 'W' -> new int[] {x - 1, y};
            default -> new int[] {x, y};
        };
    }

    private record ItemSense(boolean itemHere, boolean itemAhead, String itemsJson) {
    }

    private static long cellKey(int x, int y) {
        return (((long) x) << 32) ^ (y & 0xffffffffL);
    }

    private static void sleepQuietly(int ms) {
        try {
            Thread.sleep(ms);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private record EpisodeResult(boolean reachedExit, int steps, RunGrade grade) {
        EpisodeResult(boolean reachedExit, int steps) {
            this(reachedExit, steps, null);
        }
    }
}
