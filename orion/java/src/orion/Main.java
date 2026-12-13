package orion;

import orion.dashboard.Dashboard;
import orion.dashboard.TerminalDotView;
import orion.mapping.OccupancyMap;
import orion.maze.Maze;
import orion.mission.MissionControl;
import orion.motors.MotorController;
import orion.navigation.BrainClient;
import orion.robot.Robot;
import orion.sensors.DistanceSensor;

/**
 * Entry point for the Java side of ORION.
 *
 * Start the Python brain first, then run this class.
 *
 * Optional args:
 *   --host 127.0.0.1
 *   --port 8765
 *   --episodes 15
 *   --delay 80
 *   --max-steps 250
 *   --maze easy|hard     (default: easy)
 *   --terminal           (print a moving 'o' dot in the terminal)
 *   --headless           (no Swing window)
 */
public final class Main {
    private Main() {
    }

    public static void main(String[] args) throws Exception {
        String hostArg = "127.0.0.1";
        int portArg = 8765;
        int episodesArg = 15;
        int delayMsArg = 80;
        int maxStepsArg = 250;
        boolean headlessArg = false;
        boolean terminalArg = false;
        String mazeNameArg = "easy";

        for (int i = 0; i < args.length; i++) {
            switch (args[i]) {
                case "--host" -> hostArg = args[++i];
                case "--port" -> portArg = Integer.parseInt(args[++i]);
                case "--episodes" -> episodesArg = Integer.parseInt(args[++i]);
                case "--delay" -> delayMsArg = Integer.parseInt(args[++i]);
                case "--max-steps" -> maxStepsArg = Integer.parseInt(args[++i]);
                case "--maze" -> mazeNameArg = args[++i];
                case "--terminal" -> terminalArg = true;
                case "--headless" -> headlessArg = true;
                default -> System.out.println("Unknown arg: " + args[i]);
            }
        }

        final String host = hostArg;
        final int port = portArg;
        final int episodes = episodesArg;
        final int delayMs = delayMsArg;
        final int maxSteps = maxStepsArg;
        final boolean headless = headlessArg;
        final boolean terminal = terminalArg || headlessArg;
        final String mazeName = mazeNameArg;

        Maze maze = Maze.byName(mazeName);
        System.out.println("ORION maze (" + mazeName + "):");
        System.out.println("Legend: # wall  . floor  S start  E exit  o = robot later");
        maze.printToTerminal();
        System.out.println();

        Robot robot = new Robot(maze.getStartX(), maze.getStartY(), 'E');
        MotorController motors = new MotorController(maze, robot);
        DistanceSensor sensors = new DistanceSensor(maze, robot);
        OccupancyMap map = new OccupancyMap(maze.getWidth(), maze.getHeight());
        TerminalDotView terminalDot = new TerminalDotView(terminal);

        Dashboard dashboard = new Dashboard();
        if (!headless) {
            dashboard.show();
        } else {
            dashboard.appendLog("Headless mode — dashboard window hidden");
        }

        System.out.println("Connecting to Python brain at " + host + ":" + port + " ...");
        BrainClient brain = new BrainClient(host, port);
        try {
            brain.connect();
        } catch (Exception e) {
            System.err.println("Could not connect to the Python brain.");
            System.err.println("Start it first:  cd orion/python && python3 -m brain.server");
            System.err.println("Details: " + e.getMessage());
            dashboard.setStatus("Brain offline");
            dashboard.appendLog("ERROR: brain offline — " + e.getMessage());
            if (headless) {
                System.exit(1);
            }
            return;
        }
        System.out.println("Connected.");

        MissionControl mission = new MissionControl(
                maze, robot, motors, sensors, map, brain, dashboard, terminalDot, maxSteps, delayMs
        );

        dashboard.setPauseHandler(ignored -> mission.requestPauseToggle());
        dashboard.setStopHandler(ignored -> mission.stop());

        Thread missionThread = new Thread(() -> {
            try {
                mission.runEpisodes(episodes);
            } catch (Exception e) {
                e.printStackTrace();
                dashboard.setStatus("Error: " + e.getMessage());
                dashboard.appendLog("ERROR: " + e.getMessage());
            } finally {
                brain.close();
                if (headless) {
                    // In headless/CI mode, exit after training so scripts can finish.
                    System.exit(0);
                }
            }
        }, "orion-mission");
        missionThread.setDaemon(false);
        missionThread.start();
    }
}
