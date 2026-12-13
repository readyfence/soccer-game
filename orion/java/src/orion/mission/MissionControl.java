package orion.mission;

import orion.dashboard.Dashboard;
import orion.dashboard.TerminalDotView;
import orion.hardware.DistanceSensorDriver;
import orion.maze.Curriculum;
import orion.maze.Maze;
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
                String clearMsg = "ORION GOT THROUGH OK — episode " + episode
                        + " | level " + world.getLevel().getName()
                        + " | seed " + world.getLevel().getSeed()
                        + " | " + result.steps + " steps";
                System.out.println("*** " + clearMsg + " ***");
                dashboard.appendLog(clearMsg);
                dashboard.setStatus("GOT THROUGH OK");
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

        BrainClient.BrainReply resetReply = brain.sendReset(episode, levelName, levelIndex);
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
                levelName, levelSeed, episode, 0, "START"
        );

        boolean bumped = false;
        boolean reachedExit = false;
        int finishedSteps = 0;

        for (int step = 1; step <= maxSteps && running; step++) {
            while (pauseRequested && running) {
                sleepQuietly(50);
            }
            if (!running) {
                break;
            }

            DistanceSensorDriver.SensorReading reading = world.getSensors().readAll();
            boolean atExit = world.getMaze().isExit(world.getRobot().getX(), world.getRobot().getY());

            BrainClient.BrainReply reply = brain.sendObservation(
                    world.getRobot().getX(),
                    world.getRobot().getY(),
                    world.getRobot().getHeading(),
                    reading.front(),
                    reading.left(),
                    reading.right(),
                    atExit,
                    bumped,
                    step,
                    levelName,
                    levelIndex,
                    world.getMaze().getExitX(),
                    world.getMaze().getExitY(),
                    maxSteps
            );

            String command = reply.command == null ? "STOP" : reply.command.toUpperCase();
            if (reply.done || "STOP".equals(command)) {
                reachedExit = world.getMaze().isExit(world.getRobot().getX(), world.getRobot().getY());
                finishedSteps = step;
                dashboard.refresh(
                        world.getMaze(), world.getRobot(), world.getMap(), step, reply.totalReward, command,
                        reply.epsilon, reply.qStates, reply.updates, reply.lifetimeReward, reply.completions
                );
                dashboard.recordReward(reply.reward);
                dashboard.endEpisode(episode, step, reply.totalReward, reachedExit, reply.lifetimeReward, reply.completions);
                terminalDot.showFrame(world.getMaze(), world.getRobot(), episode, step, command);
                liveSnapshot.write(
                        world.getMaze(), world.getRobot(), world.getMap(),
                        levelName, levelSeed, episode, step, command
                );
                terminalDot.showDone(reachedExit, step);
                break;
            }

            world.getMotors().apply(command);
            bumped = world.getMotors().wasLastMoveBlocked();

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
                    levelName, levelSeed, episode, step, command
            );

            if (world.getMaze().isExit(world.getRobot().getX(), world.getRobot().getY())) {
                DistanceSensorDriver.SensorReading finalReading = world.getSensors().readAll();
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
                        maxSteps
                );
                reachedExit = true;
                finishedSteps = step;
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
                        levelName, levelSeed, episode, step, "EXIT"
                );
                terminalDot.showDone(true, step);
                break;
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

        return new EpisodeResult(reachedExit, finishedSteps);
    }

    private static void sleepQuietly(int ms) {
        try {
            Thread.sleep(ms);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private record EpisodeResult(boolean reachedExit, int steps) {
    }
}
