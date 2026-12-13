package orion.hardware;

import java.util.List;
import java.util.Optional;

/**
 * Hardware boundary for ORION's vacuum attachment.
 *
 * Simulated mode sucks debris from the maze overlay. Real hardware later
 * can implement the same interface with a suction motor / brush.
 */
public interface VacuumDriver {
    /**
     * Vacuum the cell under ORION's feet.
     *
     * @return the item picked up, or empty if the cell was already clean
     */
    Optional<Pickup> suckHere();

    /**
     * Vacuum the adjacent cell ORION is facing (plus underfoot as a free pass).
     *
     * @return the item picked up, or empty if nothing was there
     */
    Optional<Pickup> suckFacing();

    /** All debris still on the floor (not yet collected). */
    List<DebrisView> remaining();

    /** All debris for this maze (collected + remaining). */
    List<DebrisView> all();

    int collectedCount();

    int totalCount();

    /** Reset collected flags for a new episode (same maze layout). */
    void resetEpisode();

    /** One scooped item. */
    record Pickup(String id, String kind, int x, int y) {
    }

    /** Snapshot of one debris pile for observations / canvas. */
    record DebrisView(String id, String kind, int x, int y, boolean collected) {
    }
}
