package orion.motors;

import orion.hardware.MotorDriver;

/**
 * Placeholder for a physical motor controller (PWM / serial / ROS).
 *
 * Wire this class to Huxley's real drivetrain without changing MissionControl.
 * Until then, constructing it fails fast so we never silently pretend to move.
 */
public class RealMotorDriver implements MotorDriver {
    public RealMotorDriver() {
        throw new UnsupportedOperationException(
                "RealMotorDriver is not wired yet. Implement PWM/serial drive here, "
                        + "then pass --hardware real. Until then use the simulated MotorController."
        );
    }

    @Override
    public boolean apply(String command) {
        throw new UnsupportedOperationException("RealMotorDriver not implemented");
    }

    @Override
    public boolean wasLastMoveBlocked() {
        throw new UnsupportedOperationException("RealMotorDriver not implemented");
    }
}
