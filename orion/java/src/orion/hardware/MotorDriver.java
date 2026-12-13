package orion.hardware;

/**
 * Hardware boundary for drive motors.
 *
 * Simulation and real robots both implement this interface so mission code
 * never talks to PWM, I2C, or grid math directly.
 *
 * High-level commands match the Python brain:
 *   FORWARD, TURN_LEFT, TURN_RIGHT, STOP
 */
public interface MotorDriver {
    /**
     * Apply one high-level command.
     *
     * @return true if the command was understood
     */
    boolean apply(String command);

    /** True if the last FORWARD hit a wall / stall (or out-of-bounds in sim). */
    boolean wasLastMoveBlocked();
}
