package orion.maze;

/**
 * A scrap of dust / crumb / debris sitting on an open corridor cell.
 *
 * Items are an overlay (not a grid letter). ORION's vacuum picks them up;
 * pits never hold items.
 */
public final class DebrisItem {
    public final String id;
    public final String kind;
    public final int x;
    public final int y;
    private boolean collected;

    public DebrisItem(String id, String kind, int x, int y) {
        this.id = id;
        this.kind = kind;
        this.x = x;
        this.y = y;
        this.collected = false;
    }

    public boolean isCollected() {
        return collected;
    }

    public void markCollected() {
        collected = true;
    }

    public void resetCollected() {
        collected = false;
    }
}
