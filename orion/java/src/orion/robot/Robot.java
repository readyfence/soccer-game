package orion.robot;

/**
 * ORION's body in the simulation: where it is and which way it faces.
 *
 * Heading uses compass letters:
 *   N = north (up on screen, y decreases)
 *   E = east  (right, x increases)
 *   S = south (down, y increases)
 *   W = west  (left, x decreases)
 */
public class Robot {
    private int x;
    private int y;
    private char heading;

    public Robot(int startX, int startY, char heading) {
        this.x = startX;
        this.y = startY;
        this.heading = normalizeHeading(heading);
    }

    public int getX() {
        return x;
    }

    public int getY() {
        return y;
    }

    public char getHeading() {
        return heading;
    }

    public void setPosition(int x, int y) {
        this.x = x;
        this.y = y;
    }

    public void setHeading(char heading) {
        this.heading = normalizeHeading(heading);
    }

    public void turnLeft() {
        heading = switch (heading) {
            case 'N' -> 'W';
            case 'W' -> 'S';
            case 'S' -> 'E';
            case 'E' -> 'N';
            default -> 'N';
        };
    }

    public void turnRight() {
        heading = switch (heading) {
            case 'N' -> 'E';
            case 'E' -> 'S';
            case 'S' -> 'W';
            case 'W' -> 'N';
            default -> 'N';
        };
    }

    /** Cell one step in the current heading (does not move the robot). */
    public int[] cellAhead() {
        return cellInDirection(heading);
    }

    public int[] cellToLeft() {
        return cellInDirection(leftOf(heading));
    }

    public int[] cellToRight() {
        return cellInDirection(rightOf(heading));
    }

    public int[] cellInDirection(char dir) {
        int nx = x;
        int ny = y;
        switch (dir) {
            case 'N' -> ny -= 1;
            case 'E' -> nx += 1;
            case 'S' -> ny += 1;
            case 'W' -> nx -= 1;
            default -> {
            }
        }
        return new int[] {nx, ny};
    }

    public static char leftOf(char heading) {
        return switch (heading) {
            case 'N' -> 'W';
            case 'W' -> 'S';
            case 'S' -> 'E';
            case 'E' -> 'N';
            default -> 'N';
        };
    }

    public static char rightOf(char heading) {
        return switch (heading) {
            case 'N' -> 'E';
            case 'E' -> 'S';
            case 'S' -> 'W';
            case 'W' -> 'N';
            default -> 'N';
        };
    }

    private static char normalizeHeading(char heading) {
        char h = Character.toUpperCase(heading);
        if (h != 'N' && h != 'E' && h != 'S' && h != 'W') {
            throw new IllegalArgumentException("Heading must be N, E, S, or W");
        }
        return h;
    }
}
