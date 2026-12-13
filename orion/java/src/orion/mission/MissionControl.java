package orion.mission;

import orion.dashboard.Dashboard;
import orion.dashboard.TerminalDotView;
import orion.mapping.OccupancyMap;
import orion.maze.Maze;
import orion.motors.MotorController;
import orion.navigation.BrainClient;
import orion.robot.Robot;
import orion.sensors.DistanceSensor;

/**
 * MissionControl is the "conductor".
 *
 * Each episode:
 *   1. Reset robot to start
 *   2. Tell Python a new episode began
 *   3. Loop: sense → ask brain → move → update map/UI
 *   4. Stop at exit, STOP command, or max steps
 */
public class MissionControl {
    private final Maze maze;
    private final Robot robot;
    private final MotorController motors;
    private final DistanceSensor sensors;
    private final OccupancyMap map;
    private final BrainClient brain;
    private final Dashboard dashboard;
    private final TerminalDotView terminalDot;
    private final int maxSteps;
    private final int stepDelayMs;

    private volatile boolean running;
    private volatile boolean pauseRequested;

    public MissionControl(
            Maze maze,
            Robot robot,
            MotorController motors,
            DistanceSensor sensors,
            OccupancyMap map,
            BrainClient brain,
            Dashboard dashboard,
            TerminalDotView terminalDot,
            int maxSteps,
            int stepDelayMs
    ) {
        this.maze = maze;
        this.robot = robot;
        this.motors = motors;
        this.sensors = sensors;
        this.map = map;
        this.brain = brain;
        this.dashboard = dashboard;
        this.terminalDot = terminalDot != null ? terminalDot : new TerminalDotView(false);
        this.maxSteps = maxSteps;
        this.stepDelayMs = stepDelayMs;
    }

    public void requestPauseToggle() {
        pauseRequested = !pauseRequested;
        dashboard.setStatus(pauseRequested ? "Paused" : "Running");
    }

    public void stop() {
        running = false;
    }

    /**
     * Run several training episodes in a background-friendly way.
     * Call from a non-EDT thread so the Swing UI stays responsive.
     */
    public void runEpisodes(int episodeCount) throws Exception {
        running = true;
        for (int episode = 1; episode <= episodeCount && running; episode++) {
            runOneEpisode(episode);
        }
        if (running) {
            dashboard.setStatus("Training finished");
        } else {
            dashboard.setStatus("Stopped");
        }
    }

    private void runOneEpisode(int episode) throws Exception {
        resetRobot();
        map.reset();
        map.markRobotCell(robot, maze);
        map.updateFromSensors(robot, sensors);

        BrainClient.BrainReply resetReply = brain.sendReset(episode);
        dashboard.beginEpisode(episode, resetReply.message);
        dashboard.refresh(
                maze, robot, map, 0, 0.0, "Episode " + episode + " started",
                resetReply.epsilon, resetReply.qStates, resetReply.updates
        );
        terminalDot.showFrame(maze, robot, episode, 0, "START");

        boolean bumped = false;
        for (int step = 1; step <= maxSteps && running; step++) {
            while (pauseRequested && running) {
                sleepQuietly(50);
            }
            if (!running) {
                break;
            }

            DistanceSensor.SensorReading reading = sensors.readAll();
            boolean atExit = maze.isExit(robot.getX(), robot.getY());

            BrainClient.BrainReply reply = brain.sendObservation(
                    robot.getX(),
                    robot.getY(),
                    robot.getHeading(),
                    reading.front(),
                    reading.left(),
                    reading.right(),
                    atExit,
                    bumped,
                    step
            );

            String command = reply.command == null ? "STOP" : reply.command.toUpperCase();
            if (reply.done || "STOP".equals(command)) {
                boolean exited = maze.isExit(robot.getX(), robot.getY());
                dashboard.refresh(
                        maze, robot, map, step, reply.totalReward, command,
                        reply.epsilon, reply.qStates, reply.updates
                );
                dashboard.recordReward(reply.reward);
                dashboard.endEpisode(episode, step, reply.totalReward, exited);
                terminalDot.showFrame(maze, robot, episode, step, command);
                terminalDot.showDone(exited, step);
                break;
            }

            motors.apply(command);
            bumped = motors.wasLastMoveBlocked();

            map.markRobotCell(robot, maze);
            map.updateFromSensors(robot, sensors);

            dashboard.refresh(
                    maze, robot, map, step, reply.totalReward, command,
                    reply.epsilon, reply.qStates, reply.updates
            );
            dashboard.recordReward(reply.reward);
            terminalDot.showFrame(maze, robot, episode, step, command);

            // If we just stepped onto the exit, send one final observation so Python
            // can apply the exit reward and update Q-learning before the episode ends.
            if (maze.isExit(robot.getX(), robot.getY())) {
                DistanceSensor.SensorReading finalReading = sensors.readAll();
                BrainClient.BrainReply finalReply = brain.sendObservation(
                        robot.getX(),
                        robot.getY(),
                        robot.getHeading(),
                        finalReading.front(),
                        finalReading.left(),
                        finalReading.right(),
                        true,
                        bumped,
                        step
                );
                dashboard.refresh(
                        maze, robot, map, step, finalReply.totalReward, "STOP",
                        finalReply.epsilon, finalReply.qStates, finalReply.updates
                );
                dashboard.recordReward(finalReply.reward);
                dashboard.endEpisode(episode, step, finalReply.totalReward, true);
                terminalDot.showFrame(maze, robot, episode, step, "EXIT");
                terminalDot.showDone(true, step);
                break;
            }

            if (step == maxSteps) {
                dashboard.endEpisode(episode, step, reply.totalReward, false);
                terminalDot.showDone(false, step);
            }

            sleepQuietly(stepDelayMs);
        }
    }

    private void resetRobot() {
        robot.setPosition(maze.getStartX(), maze.getStartY());
        robot.setHeading('E');
    }

    private static void sleepQuietly(int ms) {
        try {
            Thread.sleep(ms);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
