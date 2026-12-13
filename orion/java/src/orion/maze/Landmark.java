package orion.maze;

/**
 * A distinctive marker painted on a corridor / junction cell.
 *
 * ORION's camera photographs these so the brain can recognize "I've been
 * near this place before" and remember which ones lead into dead ends.
 */
public final class Landmark {
    public final String id;
    public final String symbol;
    public final String color;
    public final String signature;
    public final int x;
    public final int y;

    public Landmark(String id, String symbol, String color, String signature, int x, int y) {
        this.id = id;
        this.symbol = symbol;
        this.color = color;
        this.signature = signature;
        this.x = x;
        this.y = y;
    }
}
