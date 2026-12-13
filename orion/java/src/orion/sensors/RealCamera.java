package orion.sensors;

import java.util.Optional;

import orion.hardware.CameraDriver;

/**
 * Placeholder for a physical camera (USB webcam / Raspberry Pi camera).
 *
 * Wire image capture + landmark matching here later. Until then, construction
 * fails fast — use {@link SimulatedCamera} with {@code --hardware simulated}.
 */
public class RealCamera implements CameraDriver {
    public RealCamera() {
        throw new UnsupportedOperationException(
                "RealCamera is not wired yet. Capture a frame and match landmark "
                        + "signatures here, then pass --hardware real. Until then use SimulatedCamera."
        );
    }

    @Override
    public Optional<LandmarkPhoto> look() {
        throw new UnsupportedOperationException("RealCamera not implemented");
    }
}
