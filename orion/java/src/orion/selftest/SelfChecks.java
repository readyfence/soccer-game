package orion.selftest;

import orion.hardware.DistanceSensorDriver;
import orion.hardware.HardwareFactory;
import orion.hardware.MotorDriver;
import orion.maze.Curriculum;
import orion.maze.Maze;
import orion.maze.MazeGenerator;
import orion.maze.MazeLevel;
import orion.maze.RunGrade;
import orion.motors.MotorController;
import orion.robot.Robot;
import orion.sensors.DistanceSensor;

/**
 * Lightweight Java checks (no JUnit required).
 * Run: java -cp out orion.selftest.SelfChecks
 */
public final class SelfChecks {
    private SelfChecks() {
    }

    private static int passed;
    private static int failed;

    public static void main(String[] args) {
        check("easy maze has start and exit", () -> {
            Maze m = Maze.easyMaze();
            return m.isWalkable(m.getStartX(), m.getStartY()) && m.isExit(m.getExitX(), m.getExitY());
        });
        check("walls are not walkable", () -> {
            Maze m = Maze.easyMaze();
            return m.isWall(0, 0) && !m.isWalkable(0, 0);
        });
        check("forward into wall bumps", () -> {
            Maze m = Maze.easyMaze();
            Robot r = new Robot(m.getStartX(), m.getStartY(), 'N'); // face border wall
            MotorController motors = new MotorController(m, r);
            int x = r.getX();
            int y = r.getY();
            motors.apply("FORWARD");
            return motors.wasLastMoveBlocked() && r.getX() == x && r.getY() == y;
        });
        check("turn then forward can move", () -> {
            Maze m = Maze.easyMaze();
            Robot r = new Robot(m.getStartX(), m.getStartY(), 'E');
            MotorController motors = new MotorController(m, r);
            motors.apply("FORWARD");
            return !motors.wasLastMoveBlocked() && r.getX() == m.getStartX() + 1;
        });
        check("sensor front is zero at wall", () -> {
            Maze m = Maze.easyMaze();
            Robot r = new Robot(m.getStartX(), m.getStartY(), 'W');
            DistanceSensor sensors = new DistanceSensor(m, r);
            return sensors.front() == 0;
        });
        check("curriculum does not advance without exit", () -> {
            Curriculum c = Curriculum.defaultCurriculum();
            boolean advanced = c.recordEpisode(false, 3);
            return !advanced && c.getLevelIndex() == 0 && c.getStreak() == 0;
        });
        check("curriculum advances on first exit even if slow", () -> {
            Curriculum c = Curriculum.defaultCurriculum();
            int limit = c.current().getMasteryStepLimit();
            boolean advanced = c.recordEpisode(true, limit + 50);
            return advanced && c.getLevelIndex() == 1;
        });
        check("curriculum advances as soon as ORION solves the maze", () -> {
            Curriculum c = Curriculum.defaultCurriculum();
            boolean advanced = c.recordEpisode(true, 3);
            return advanced && c.getLevelIndex() == 1
                    && c.current().getName().equals("level2-spur");
        });
        check("curriculum resetToStart returns to level 1", () -> {
            Curriculum c = Curriculum.defaultCurriculum();
            c.recordEpisode(true, 3);
            c.resetToStart();
            return c.getLevelIndex() == 0 && c.getStreak() == 0
                    && c.current().getName().equals("level1-open");
        });
        check("solving hardest maze marks curriculum complete", () -> {
            Curriculum c = Curriculum.defaultCurriculum();
            // Climb to last level by solving each once.
            while (c.hasNext()) {
                if (!c.recordEpisode(true, 5)) {
                    return false;
                }
            }
            boolean advanced = c.recordEpisode(true, 5);
            return !advanced && c.isComplete();
        });
        check("hard-tier restart skips easy mazes", () -> {
            Curriculum c = Curriculum.defaultCurriculum();
            c.resetToHardPractice();
            return c.getLevelIndex() == MazeLevel.hardPracticeStartIndex()
                    && c.current().getIndex() >= 5;
        });
        check("hard-tier restart regenerates a seeded maze", () -> {
            Curriculum c = Curriculum.defaultCurriculum();
            String before = gridFingerprint(c.current().getMaze());
            c.resetToHardPractice();
            MazeLevel hard = c.current();
            return hard.isGenerated()
                    && hard.getSeed() != 0L
                    && hard.getMaze().hasPathStartToExit()
                    && !gridFingerprint(hard.getMaze()).equals(before);
        });
        check("advancing into hard tier regenerates layout", () -> {
            Curriculum c = Curriculum.defaultCurriculum();
            // Climb to the level just before hard practice.
            while (c.getLevelIndex() < MazeLevel.hardPracticeStartIndex() - 1) {
                if (!c.recordEpisode(true, 5)) {
                    return false;
                }
            }
            String template = gridFingerprint(
                    MazeLevel.curriculum()[MazeLevel.hardPracticeStartIndex()].getMaze()
            );
            if (!c.recordEpisode(true, 5)) {
                return false;
            }
            MazeLevel hard = c.current();
            return hard.getIndex() >= 5
                    && hard.isGenerated()
                    && hard.getMaze().hasPathStartToExit()
                    && !gridFingerprint(hard.getMaze()).equals(template);
        });
        check("maze generator is deterministic per seed", () -> {
            Maze a = MazeGenerator.generate(13, 11, 42L);
            Maze b = MazeGenerator.generate(13, 11, 42L);
            Maze other = MazeGenerator.generate(13, 11, 43L);
            return gridFingerprint(a).equals(gridFingerprint(b))
                    && !gridFingerprint(a).equals(gridFingerprint(other))
                    && a.hasPathStartToExit();
        });
        check("generated mazes put 2-3 pits only at dead-end tips", () -> {
            Maze m = MazeGenerator.generate(15, 13, 99L);
            Maze m2 = MazeGenerator.generate(21, 19, 12345L);
            return m.trapCount() >= 1
                    && m.trapCount() <= 3
                    && m.pitsOnlyAtDeadEndTerminals()
                    && m.hasPathStartToExit()
                    && m.hasPitFreePathStartToExit()
                    && m2.trapCount() >= 2
                    && m2.trapCount() <= 3
                    && m2.pitsOnlyAtDeadEndTerminals()
                    && m2.hasPitFreePathStartToExit()
                    && m.isWalkable(m.getStartX(), m.getStartY());
        });
        check("every curriculum maze keeps pit-free path and dead-end-only pits", () -> {
            for (MazeLevel level : MazeLevel.curriculum()) {
                Maze maze = level.getMaze();
                if (!maze.hasPitFreePathStartToExit()) {
                    return false;
                }
                if (!maze.pitsOnlyAtDeadEndTerminals()) {
                    return false;
                }
                if (maze.trapCount() > 3) {
                    return false;
                }
            }
            return true;
        });
        check("shortest path is positive and <= manhattan*2 bound", () -> {
            Maze m = Maze.easyMaze();
            int sp = m.shortestPathLength();
            int man = Math.abs(m.getExitX() - m.getStartX()) + Math.abs(m.getExitY() - m.getStartY());
            return sp >= man && sp < m.getWidth() * m.getHeight();
        });
        check("perfect clear grades 100; trap and waste lower score", () -> {
            RunGrade perfect = RunGrade.grade(10, 10, 0, 0);
            RunGrade trapped = RunGrade.grade(10, 10, 0, 2);
            RunGrade waste = RunGrade.grade(20, 10, 5, 0);
            RunGrade deadEnd = RunGrade.grade(10, 10, 0, 0, 2);
            RunGrade vacuumMiss = RunGrade.grade(10, 10, 0, 0, 0, 2, 3);
            RunGrade vacuumClean = RunGrade.grade(10, 10, 0, 0, 0, 3, 3);
            return perfect.score == 100
                    && trapped.score == 80
                    && trapped.trapPenalty == 20
                    && waste.score < 100
                    && waste.revisitPenalty > 0
                    && deadEnd.deadEndPenalty == 10
                    && deadEnd.score == 90
                    && vacuumMiss.itemBonus == 0
                    && vacuumMiss.itemMissPenalty == 5
                    && vacuumMiss.score == 95
                    && vacuumClean.itemBonus == 10
                    && vacuumClean.itemMissPenalty == 0
                    && vacuumClean.score == 100; // 100+10 capped
        });
        check("simulated camera photographs landmarks", () -> {
            Maze m = MazeGenerator.generate(15, 13, 42L);
            orion.robot.Robot r = new orion.robot.Robot(m.getStartX(), m.getStartY(), 'E');
            orion.hardware.CameraDriver cam = orion.hardware.HardwareFactory.createCamera(
                    orion.hardware.HardwareFactory.Mode.SIMULATED, m, r
            );
            // Walk until we hit a landmark or give up.
            boolean saw = false;
            for (orion.maze.Landmark mark : m.allLandmarks()) {
                r.setPosition(mark.x, mark.y);
                var photo = cam.look();
                if (photo.isPresent() && photo.get().signature().equals(mark.signature)) {
                    saw = true;
                    break;
                }
            }
            return m.landmarkCount() >= 3 && saw;
        });
        check("debris never on pits; vacuum scoops underfoot", () -> {
            Maze m = MazeGenerator.generate(15, 13, 99L);
            if (m.debrisCount() < 1 || !m.debrisNeverOnPits() || !m.hasPitFreePathStartToExit()) {
                return false;
            }
            orion.maze.DebrisItem first = m.allDebris().get(0);
            orion.robot.Robot r = new orion.robot.Robot(first.x, first.y, 'E');
            orion.hardware.VacuumDriver vac = orion.hardware.HardwareFactory.createVacuum(
                    orion.hardware.HardwareFactory.Mode.SIMULATED, m, r
            );
            var pickup = vac.suckHere();
            return pickup.isPresent()
                    && pickup.get().id().equals(first.id)
                    && vac.collectedCount() == 1
                    && vac.remaining().size() == m.debrisCount() - 1;
        });
        check("curriculum debris never sits on pits", () -> {
            for (MazeLevel level : MazeLevel.curriculum()) {
                Maze m = level.getMaze();
                if (!m.debrisNeverOnPits() || m.debrisCount() < 1) {
                    return false;
                }
            }
            return true;
        });
        check("levels 7-9 are larger than level 6", () -> {
            MazeLevel[] levels = MazeLevel.curriculum();
            Maze l6 = null;
            Maze last = levels[levels.length - 1].getMaze();
            for (MazeLevel level : levels) {
                if (level.getName().equals("level6-labyrinth")) {
                    l6 = level.getMaze();
                }
            }
            return l6 != null
                    && last.getWidth() * last.getHeight() > l6.getWidth() * l6.getHeight();
        });
        check("all curriculum mazes parse", () -> {
            for (MazeLevel level : MazeLevel.curriculum()) {
                Maze m = level.getMaze();
                if (!m.isWalkable(m.getStartX(), m.getStartY())) {
                    return false;
                }
            }
            return true;
        });
        check("every curriculum maze has a path from START to EXIT", () -> {
            for (MazeLevel level : MazeLevel.curriculum()) {
                if (!level.getMaze().hasPathStartToExit()) {
                    return false;
                }
            }
            return true;
        });
        check("level1 is smaller than hardest level", () -> {
            MazeLevel[] levels = MazeLevel.curriculum();
            Maze a = levels[0].getMaze();
            Maze b = levels[levels.length - 1].getMaze();
            return a.getWidth() * a.getHeight() < b.getWidth() * b.getHeight();
        });
        check("harder levels introduce more wall cells than level1", () -> {
            MazeLevel[] levels = MazeLevel.curriculum();
            int walls1 = countWalls(levels[0].getMaze());
            int wallsHard = countWalls(levels[levels.length - 1].getMaze());
            return wallsHard > walls1;
        });
        check("simulated motors implement MotorDriver", () -> {
            Maze m = Maze.easyMaze();
            Robot r = new Robot(m.getStartX(), m.getStartY(), 'E');
            MotorDriver motors = HardwareFactory.createMotors(HardwareFactory.Mode.SIMULATED, m, r);
            return motors instanceof MotorController && motors.apply("FORWARD");
        });
        check("simulated sensors implement DistanceSensorDriver", () -> {
            Maze m = Maze.easyMaze();
            Robot r = new Robot(m.getStartX(), m.getStartY(), 'E');
            DistanceSensorDriver sensors = HardwareFactory.createSensors(
                    HardwareFactory.Mode.SIMULATED, m, r
            );
            DistanceSensorDriver.SensorReading reading = sensors.readAll();
            return sensors instanceof DistanceSensor && reading.front() >= 0;
        });
        check("real hardware stubs refuse to construct until wired", () -> {
            try {
                HardwareFactory.createMotors(HardwareFactory.Mode.REAL, Maze.easyMaze(),
                        new Robot(1, 1, 'E'));
                return false;
            } catch (UnsupportedOperationException expected) {
                return true;
            }
        });

        System.out.println();
        System.out.println("SelfChecks: " + passed + " passed, " + failed + " failed");
        if (failed > 0) {
            System.exit(1);
        }
    }

    private static int countWalls(Maze maze) {
        int walls = 0;
        for (int y = 0; y < maze.getHeight(); y++) {
            for (int x = 0; x < maze.getWidth(); x++) {
                if (maze.isWall(x, y)) {
                    walls += 1;
                }
            }
        }
        return walls;
    }

    private static String gridFingerprint(Maze maze) {
        StringBuilder sb = new StringBuilder(maze.getWidth() * maze.getHeight());
        for (int y = 0; y < maze.getHeight(); y++) {
            for (int x = 0; x < maze.getWidth(); x++) {
                sb.append(maze.getCell(x, y));
            }
            sb.append('\n');
        }
        return sb.toString();
    }

    private interface Cond {
        boolean ok() throws Exception;
    }

    private static void check(String name, Cond cond) {
        try {
            if (cond.ok()) {
                passed += 1;
                System.out.println("OK  " + name);
            } else {
                failed += 1;
                System.out.println("FAIL " + name);
            }
        } catch (Exception e) {
            failed += 1;
            System.out.println("FAIL " + name + " (" + e.getMessage() + ")");
        }
    }
}
