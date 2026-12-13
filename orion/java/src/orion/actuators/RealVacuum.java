package orion.actuators;

import java.util.List;
import java.util.Optional;

import orion.hardware.VacuumDriver;

/**
 * Placeholder for a physical vacuum / brush attachment.
 *
 * Throws until Huxley wires suction control (PWM / relay / serial).
 * Do not call this from MissionControl — HardwareFactory only constructs it
 * in {@code REAL} mode.
 */
public class RealVacuum implements VacuumDriver {
    public RealVacuum() {
        throw new UnsupportedOperationException(
                "RealVacuum is a stub — wire suction hardware before using --hardware real"
        );
    }

    @Override
    public Optional<Pickup> suckHere() {
        throw new UnsupportedOperationException("RealVacuum not wired");
    }

    @Override
    public Optional<Pickup> suckFacing() {
        throw new UnsupportedOperationException("RealVacuum not wired");
    }

    @Override
    public List<DebrisView> remaining() {
        throw new UnsupportedOperationException("RealVacuum not wired");
    }

    @Override
    public List<DebrisView> all() {
        throw new UnsupportedOperationException("RealVacuum not wired");
    }

    @Override
    public int collectedCount() {
        return 0;
    }

    @Override
    public int totalCount() {
        return 0;
    }

    @Override
    public void resetEpisode() {
        throw new UnsupportedOperationException("RealVacuum not wired");
    }
}
