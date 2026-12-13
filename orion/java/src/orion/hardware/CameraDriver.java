package orion.hardware;

import java.util.Optional;

/**
 * Hardware boundary for ORION's (simulated) camera.
 *
 * The camera does not see the whole maze — it only "takes a photo" of a
 * landmark when ORION is standing on that cell. Real hardware later can
 * implement the same interface with a webcam / Pi camera.
 */
public interface CameraDriver {
    /**
     * Capture a landmark photo at the robot's current cell.
     *
     * @return empty when this cell has no landmark (plain corridor / wall)
     */
    Optional<LandmarkPhoto> look();

    /**
     * One landmark snapshot: id + visual signature the brain can remember.
     *
     * {@code signature} is what recognition uses (stable for this maze layout).
     * {@code symbol} / {@code color} are for the canvas photo album.
     */
    record LandmarkPhoto(
            String id,
            String signature,
            String symbol,
            String color,
            int x,
            int y
    ) {
    }
}
