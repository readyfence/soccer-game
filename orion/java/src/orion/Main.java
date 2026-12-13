package orion;

import orion.dashboard.Dashboard;
import orion.dashboard.TerminalDotView;
import orion.hardware.HardwareFactory;
import orion.maze.Curriculum;
import orion.maze.MazeLevel;
import orion.mission.MissionControl;
import orion.mission.World;
import orion.navigation.BrainClient;

/**
 * Entry point for the Java side of ORION.
 *
 * Optional args:
 *   --host 127.0.0.1
 *   --port 8765
 *   --episodes 80
 *   --forever             keep running episodes until Stop (ignores --episodes)
 *   --delay 40
 *   --max-steps 250
 *   --curriculum          (default) advance to harder mazes after mastery
 *   --maze easy|hard|levelN
 *   --no-curriculum       stay on one maze
 *   --terminal
 *   --headless
 *   --hardware simulated|real   motor/sensor driver (default simulated; also ORION_HARDWARE)
 */
public final class Main {
    private Main() {
    }

    public static void main(String[] args) throws Exception {
        String hostArg = "127.0.0.1";
        int portArg = 8765;
        int episodesArg = 80;
        int delayMsArg = 40;
        int maxStepsArg = 250;
        boolean headlessArg = false;
        boolean terminalArg = false;
        boolean curriculumArg = true;
        boolean foreverArg = false;
        String mazeNameArg = "curriculum";
        HardwareFactory.Mode hardwareCli = null;

        for (int i = 0; i < args.length; i++) {
            switch (args[i]) {
                case "--host" -> hostArg = args[++i];
                case "--port" -> portArg = Integer.parseInt(args[++i]);
                case "--episodes" -> episodesArg = Integer.parseInt(args[++i]);
                case "--forever" -> foreverArg = true;
                case "--delay" -> delayMsArg = Integer.parseInt(args[++i]);
                case "--max-steps" -> maxStepsArg = Integer.parseInt(args[++i]);
                case "--maze" -> {
                    mazeNameArg = args[++i];
                    curriculumArg = false;
                }
                case "--curriculum" -> curriculumArg = true;
                case "--no-curriculum" -> curriculumArg = false;
                case "--terminal" -> terminalArg = true;
                case "--headless" -> headlessArg = true;
                case "--hardware" -> hardwareCli = HardwareFactory.parseMode(args[++i]);
                default -> System.out.println("Unknown arg: " + args[i]);
            }
        }
        if (foreverArg) {
            episodesArg = 0; // MissionControl: <= 0 means forever
        }

        final String host = hostArg;
        final int port = portArg;
        final int episodes = episodesArg;
        final int delayMs = delayMsArg;
        final int maxSteps = maxStepsArg;
        final boolean headless = headlessArg;
        final boolean terminal = terminalArg || headlessArg;
        final boolean useCurriculum = curriculumArg;

        Curriculum curriculum = Curriculum.defaultCurriculum();
        MazeLevel startLevel = useCurriculum ? curriculum.current() : MazeLevel.byName(mazeNameArg);
        if (!useCurriculum) {
            // Single-maze mode still uses a tiny curriculum wrapper for status text.
            curriculum = new Curriculum(new MazeLevel[] {startLevel});
        }

        HardwareFactory.Mode hardwareMode = HardwareFactory.fromEnvOrDefault(hardwareCli);
        World world = new World(startLevel, hardwareMode);
        System.out.println("ORION starting level: " + startLevel.getName());
        System.out.println(useCurriculum ? "Mode: curriculum (gets harder after mastery)" : "Mode: single maze");
        System.out.println("Hardware: " + hardwareMode + " (MotorDriver / DistanceSensorDriver)");
        System.out.println("Legend: bold # / black bricks = walls | . = floor | E = exit | o = robot");
        world.getMaze().printToTerminal();
        System.out.println();

        TerminalDotView terminalDot = new TerminalDotView(terminal);
        Dashboard dashboard = new Dashboard();
        if (!headless) {
            dashboard.show();
        } else {
            dashboard.appendLog("Headless mode — dashboard window hidden");
        }
        dashboard.setLevelInfo(startLevel.getName(), curriculum.statusLine());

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
                world, brain, dashboard, terminalDot, curriculum, useCurriculum, maxSteps, delayMs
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
                    System.exit(0);
                }
            }
        }, "orion-mission");
        missionThread.setDaemon(false);
        missionThread.start();
    }
}
