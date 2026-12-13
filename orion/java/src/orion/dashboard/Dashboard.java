package orion.dashboard;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.SwingUtilities;
import javax.swing.border.EmptyBorder;

import orion.mapping.OccupancyMap;
import orion.maze.Maze;
import orion.robot.Robot;

/**
 * Swing dashboard: maze animation, stats, and a simple reward graph.
 *
 * All public update methods are safe to call from a background mission thread;
 * they marshal UI changes onto the Swing event thread.
 */
public class Dashboard {
    private final JFrame frame;
    private final MazePanel mazePanel;
    private final RewardGraphPanel graphPanel;
    private final JLabel learningLabel;
    private final JLabel levelLabel;
    private final JLabel episodeLabel;
    private final JLabel stepLabel;
    private final JLabel rewardLabel;
    private final JLabel lifetimeLabel;
    private final JLabel completionsLabel;
    private final JLabel visitedLabel;
    private final JLabel epsilonLabel;
    private final JLabel qStatesLabel;
    private final JLabel statusLabel;
    private final JTextArea logArea;

    private Consumer<Void> onPauseToggle = ignored -> {
    };
    private Consumer<Void> onStop = ignored -> {
    };

    public Dashboard() {
        frame = new JFrame("ORION — Maze Dashboard");
        frame.setDefaultCloseOperation(JFrame.DISPOSE_ON_CLOSE);
        frame.setLayout(new BorderLayout(12, 12));

        mazePanel = new MazePanel();
        graphPanel = new RewardGraphPanel();

        learningLabel = statLabel("RL: Q-learning");
        levelLabel = statLabel("Level: -");
        episodeLabel = statLabel("Episode: -");
        stepLabel = statLabel("Step: 0");
        rewardLabel = statLabel("Episode reward: 0.0");
        lifetimeLabel = statLabel("Lifetime reward: 0.0");
        completionsLabel = statLabel("Completions: 0");
        visitedLabel = statLabel("Visited: 0");
        epsilonLabel = statLabel("Explore ε: -");
        qStatesLabel = statLabel("Q-states: 0");
        statusLabel = statLabel("Status: Idle");

        JPanel stats = new JPanel();
        stats.setLayout(new java.awt.GridLayout(0, 1, 4, 4));
        stats.setBorder(new EmptyBorder(8, 8, 8, 8));
        stats.add(learningLabel);
        stats.add(levelLabel);
        stats.add(episodeLabel);
        stats.add(stepLabel);
        stats.add(rewardLabel);
        stats.add(lifetimeLabel);
        stats.add(completionsLabel);
        stats.add(visitedLabel);
        stats.add(epsilonLabel);
        stats.add(qStatesLabel);
        stats.add(statusLabel);

        JButton pauseButton = new JButton("Pause / Resume");
        pauseButton.addActionListener(e -> onPauseToggle.accept(null));
        JButton stopButton = new JButton("Stop");
        stopButton.addActionListener(e -> onStop.accept(null));

        JPanel buttons = new JPanel();
        buttons.add(pauseButton);
        buttons.add(stopButton);
        stats.add(buttons);

        logArea = new JTextArea(8, 40);
        logArea.setEditable(false);
        logArea.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 12));
        JScrollPane logScroll = new JScrollPane(logArea);
        logScroll.setBorder(BorderFactory.createTitledBorder("Mission log"));

        JPanel right = new JPanel(new BorderLayout(8, 8));
        right.add(stats, BorderLayout.NORTH);
        right.add(graphPanel, BorderLayout.CENTER);
        right.add(logScroll, BorderLayout.SOUTH);

        JPanel root = new JPanel(new BorderLayout(12, 12));
        root.setBorder(new EmptyBorder(12, 12, 12, 12));
        root.add(mazePanel, BorderLayout.CENTER);
        root.add(right, BorderLayout.EAST);

        frame.setContentPane(root);
        frame.pack();
        frame.setLocationRelativeTo(null);

        frame.addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosing(WindowEvent e) {
                onStop.accept(null);
            }
        });
    }

    public void setPauseHandler(Consumer<Void> handler) {
        this.onPauseToggle = handler != null ? handler : ignored -> {
        };
    }

    public void setStopHandler(Consumer<Void> handler) {
        this.onStop = handler != null ? handler : ignored -> {
        };
    }

    public void show() {
        SwingUtilities.invokeLater(() -> frame.setVisible(true));
    }

    public void close() {
        SwingUtilities.invokeLater(frame::dispose);
    }

    public void setStatus(String status) {
        SwingUtilities.invokeLater(() -> statusLabel.setText("Status: " + status));
    }

    public void setLevelInfo(String levelName, String statusLine) {
        SwingUtilities.invokeLater(() -> levelLabel.setText(
                statusLine == null || statusLine.isBlank()
                        ? "Level: " + levelName
                        : "Level: " + levelName + "  |  " + statusLine
        ));
    }

    public void beginEpisode(int episode, String message) {
        SwingUtilities.invokeLater(() -> {
            episodeLabel.setText("Episode: " + episode);
            stepLabel.setText("Step: 0");
            rewardLabel.setText("Episode reward: 0.0");
            graphPanel.clearEpisodeRewards();
            appendLog("Episode " + episode + " — " + (message == null || message.isBlank() ? "reset" : message));
        });
    }

    public void endEpisode(int episode, int steps, double totalReward, boolean reachedExit) {
        endEpisode(episode, steps, totalReward, reachedExit, 0.0, 0);
    }

    public void endEpisode(
            int episode,
            int steps,
            double totalReward,
            boolean reachedExit,
            double lifetimeReward,
            int completions
    ) {
        SwingUtilities.invokeLater(() -> {
            lifetimeLabel.setText(String.format("Lifetime reward: %.1f", lifetimeReward));
            completionsLabel.setText("Completions: " + completions);
            if (reachedExit) {
                appendLog(String.format(
                        "ORION GOT THROUGH OK — episode %d in %d steps (reward %.1f) | lifetime %.1f | clears %d",
                        episode, steps, totalReward, lifetimeReward, completions
                ));
            } else {
                appendLog(String.format(
                        "Episode %d ended in %d steps (no exit, reward %.1f)",
                        episode, steps, totalReward
                ));
            }
            graphPanel.commitEpisode(totalReward);
        });
    }

    public void recordReward(double reward) {
        SwingUtilities.invokeLater(() -> graphPanel.addStepReward(reward));
    }

    public void refresh(Maze maze, Robot robot, OccupancyMap map, int step, double totalReward, String lastCommand) {
        refresh(maze, robot, map, step, totalReward, lastCommand, 0.0, 0, 0, 0.0, 0);
    }

    public void refresh(
            Maze maze,
            Robot robot,
            OccupancyMap map,
            int step,
            double totalReward,
            String lastCommand,
            double epsilon,
            int qStates,
            int updates
    ) {
        refresh(maze, robot, map, step, totalReward, lastCommand, epsilon, qStates, updates, 0.0, 0);
    }

    public void refresh(
            Maze maze,
            Robot robot,
            OccupancyMap map,
            int step,
            double totalReward,
            String lastCommand,
            double epsilon,
            int qStates,
            int updates,
            double lifetimeReward,
            int completions
    ) {
        // Copy primitive state so the EDT paint does not race the mission thread.
        final int rx = robot.getX();
        final int ry = robot.getY();
        final char heading = robot.getHeading();
        final int visited = map.getVisitedCount();
        final OccupancyMap.CellState[][] snapshot = copyMap(map);

        SwingUtilities.invokeLater(() -> {
            stepLabel.setText("Step: " + step);
            rewardLabel.setText(String.format("Episode reward: %.1f", totalReward));
            lifetimeLabel.setText(String.format("Lifetime reward: %.1f", lifetimeReward));
            completionsLabel.setText("Completions: " + completions);
            visitedLabel.setText("Visited: " + visited);
            epsilonLabel.setText(String.format("Explore ε: %.2f", epsilon));
            qStatesLabel.setText("Q-states: " + qStates + "  (updates " + updates + ")");
            statusLabel.setText("Status: " + lastCommand);
            mazePanel.updateScene(maze, snapshot, map.getWidth(), map.getHeight(), rx, ry, heading, map);
            mazePanel.repaint();
        });
    }

    public void appendLog(String line) {
        if (!SwingUtilities.isEventDispatchThread()) {
            SwingUtilities.invokeLater(() -> appendLog(line));
            return;
        }
        logArea.append(line + "\n");
        logArea.setCaretPosition(logArea.getDocument().getLength());
    }

    private static JLabel statLabel(String text) {
        JLabel label = new JLabel(text);
        label.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 14));
        return label;
    }

    private static OccupancyMap.CellState[][] copyMap(OccupancyMap map) {
        OccupancyMap.CellState[][] copy = new OccupancyMap.CellState[map.getHeight()][map.getWidth()];
        for (int y = 0; y < map.getHeight(); y++) {
            for (int x = 0; x < map.getWidth(); x++) {
                copy[y][x] = map.get(x, y);
            }
        }
        return copy;
    }

    /**
     * Paper-notebook maze: white path, black ink line walls (like a maze you draw by hand).
     * START and EXIT are labeled clearly so you can always spot them.
     */
    private static class MazePanel extends JPanel {
        private static final Color PAPER = new Color(252, 248, 235);
        private static final Color INK = new Color(20, 20, 20);
        private static final Color VISITED = new Color(210, 210, 205);
        private static final Color START_WASH = new Color(200, 220, 250);
        private static final Color START_INK = new Color(25, 85, 180);
        private static final Color EXIT_WASH = new Color(200, 240, 205);
        private static final Color EXIT_INK = new Color(15, 120, 55);

        private Maze maze;
        private OccupancyMap.CellState[][] known;
        private OccupancyMap occupancy;
        private int mapW;
        private int mapH;
        private int robotX;
        private int robotY;
        private char heading = 'E';

        MazePanel() {
            setPreferredSize(new Dimension(560, 560));
            setMinimumSize(new Dimension(420, 420));
            setBackground(PAPER);
            setBorder(BorderFactory.createTitledBorder(
                    BorderFactory.createLineBorder(INK, 2),
                    "Maze (paper style) — clear START & EXIT"
            ));
        }

        void updateScene(
                Maze maze,
                OccupancyMap.CellState[][] known,
                int mapW,
                int mapH,
                int robotX,
                int robotY,
                char heading,
                OccupancyMap occupancy
        ) {
            this.maze = maze;
            this.known = known;
            this.mapW = mapW;
            this.mapH = mapH;
            this.robotX = robotX;
            this.robotY = robotY;
            this.heading = heading;
            this.occupancy = occupancy;
        }

        @Override
        protected void paintComponent(Graphics g) {
            super.paintComponent(g);
            if (maze == null) {
                return;
            }
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);

            int cols = maze.getWidth();
            int rows = maze.getHeight();
            int pad = 28;
            int size = Math.min((getWidth() - pad * 2) / cols, (getHeight() - pad * 2 - 22) / rows);
            int originX = (getWidth() - size * cols) / 2;
            int originY = (getHeight() - size * rows - 18) / 2;

            // Notebook paper fill behind the maze.
            g2.setColor(PAPER);
            g2.fillRect(originX - 8, originY - 8, size * cols + 16, size * rows + 16);

            float wallStroke = Math.max(5f, size / 4.2f);
            float thinStroke = Math.max(1.2f, size / 14f);

            // 1) Soft fill for open corridors (and visited shading).
            for (int y = 0; y < rows; y++) {
                for (int x = 0; x < cols; x++) {
                    if (maze.isWall(x, y)) {
                        continue;
                    }
                    int px = originX + x * size;
                    int py = originY + y * size;
                    if (maze.isExit(x, y)) {
                        g2.setColor(EXIT_WASH);
                    } else if (x == maze.getStartX() && y == maze.getStartY()) {
                        g2.setColor(START_WASH);
                    } else if (occupancy != null && occupancy.wasVisited(x, y)) {
                        g2.setColor(VISITED);
                    } else {
                        g2.setColor(Color.WHITE);
                    }
                    g2.fillRect(px, py, size, size);
                }
            }

            // 2) Ink walls: draw black lines on every edge of an open cell that faces a wall.
            g2.setColor(INK);
            g2.setStroke(new java.awt.BasicStroke(wallStroke, java.awt.BasicStroke.CAP_SQUARE, java.awt.BasicStroke.JOIN_MITER));
            for (int y = 0; y < rows; y++) {
                for (int x = 0; x < cols; x++) {
                    if (maze.isWall(x, y)) {
                        continue;
                    }
                    int px = originX + x * size;
                    int py = originY + y * size;
                    if (maze.isWall(x, y - 1)) {
                        g2.drawLine(px, py, px + size, py);
                    }
                    if (maze.isWall(x - 1, y)) {
                        g2.drawLine(px, py, px, py + size);
                    }
                    if (maze.isWall(x, y + 1)) {
                        g2.drawLine(px, py + size, px + size, py + size);
                    }
                    if (maze.isWall(x + 1, y)) {
                        g2.drawLine(px + size, py, px + size, py + size);
                    }
                }
            }

            // Outer notebook border around the whole maze.
            g2.setStroke(new java.awt.BasicStroke(wallStroke + 1f));
            g2.drawRect(originX, originY, size * cols, size * rows);

            // Light pencil crumbs for explored open cells (not walls).
            if (known != null) {
                g2.setStroke(new java.awt.BasicStroke(thinStroke));
                g2.setColor(new Color(120, 120, 130, 100));
                for (int y = 0; y < rows; y++) {
                    for (int x = 0; x < cols; x++) {
                        if (maze.isWall(x, y) || maze.isExit(x, y)
                                || (x == maze.getStartX() && y == maze.getStartY())) {
                            continue;
                        }
                        if (y < mapH && x < mapW && known[y][x] == OccupancyMap.CellState.OPEN) {
                            int px = originX + x * size + size / 2;
                            int py = originY + y * size + size / 2;
                            int r = Math.max(2, size / 10);
                            g2.drawOval(px - r, py - r, r * 2, r * 2);
                        }
                    }
                }
            }

            // 3) Clear START mark (always drawn — like labeling a paper maze).
            {
                int sx = maze.getStartX();
                int sy = maze.getStartY();
                int px = originX + sx * size;
                int py = originY + sy * size;
                int m = Math.max(3, size / 8);
                g2.setColor(START_INK);
                g2.setStroke(new java.awt.BasicStroke(Math.max(2.5f, size / 10f)));
                g2.drawOval(px + m, py + m, size - m * 2, size - m * 2);
                int fontSize = Math.max(11, size / 2);
                g2.setFont(new Font(Font.SERIF, Font.BOLD, fontSize));
                String mark = "S";
                int tw = g2.getFontMetrics().stringWidth(mark);
                g2.drawString(mark, px + (size - tw) / 2, py + (int) (size * 0.68));
                // Outside label so it stays readable even with the robot on the cell.
                g2.setFont(new Font(Font.SANS_SERIF, Font.BOLD, Math.max(11, size / 3)));
                g2.drawString("START", px, Math.max(14, py - 4));
            }

            // 4) Clear EXIT mark (double box + EXIT label — the finish).
            {
                int ex = maze.getExitX();
                int ey = maze.getExitY();
                int px = originX + ex * size;
                int py = originY + ey * size;
                int m = Math.max(3, size / 8);
                g2.setColor(EXIT_INK);
                g2.setStroke(new java.awt.BasicStroke(Math.max(2.8f, size / 9f)));
                g2.drawRect(px + m, py + m, size - m * 2, size - m * 2);
                g2.setStroke(new java.awt.BasicStroke(Math.max(1.4f, size / 16f)));
                g2.drawRect(px + m + 3, py + m + 3, size - m * 2 - 6, size - m * 2 - 6);
                int fontSize = Math.max(11, size / 2);
                g2.setFont(new Font(Font.SERIF, Font.BOLD, fontSize));
                String mark = "E";
                int tw = g2.getFontMetrics().stringWidth(mark);
                g2.drawString(mark, px + (size - tw) / 2, py + (int) (size * 0.68));
                g2.setFont(new Font(Font.SANS_SERIF, Font.BOLD, Math.max(11, size / 3)));
                g2.drawString("EXIT", px, Math.min(getHeight() - 6, py + size + Math.max(12, size / 3)));
            }

            // Robot: red pencil dot with a heading tick (drawn last so it sits on top).
            int rx = originX + robotX * size;
            int ry = originY + robotY * size;
            int inset = Math.max(5, size / 4);
            int cx = rx + size / 2;
            int cy = ry + size / 2;
            g2.setColor(new Color(220, 40, 40));
            g2.fillOval(rx + inset, ry + inset, size - inset * 2, size - inset * 2);
            g2.setColor(INK);
            g2.setStroke(new java.awt.BasicStroke(Math.max(1.5f, thinStroke)));
            g2.drawOval(rx + inset, ry + inset, size - inset * 2, size - inset * 2);
            int nx = cx;
            int ny = cy;
            int tip = Math.max(6, size / 3);
            switch (heading) {
                case 'N' -> ny = cy - tip;
                case 'E' -> nx = cx + tip;
                case 'S' -> ny = cy + tip;
                case 'W' -> nx = cx - tip;
                default -> {
                }
            }
            g2.setStroke(new java.awt.BasicStroke(Math.max(2f, thinStroke + 0.5f)));
            g2.drawLine(cx, cy, nx, ny);

            // Legend strip under the maze.
            g2.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 12));
            int legendY = originY + size * rows + 16;
            g2.setColor(START_INK);
            g2.drawString("START = blue circle  S", originX, legendY);
            g2.setColor(EXIT_INK);
            g2.drawString("EXIT = green box  E", originX + 200, legendY);

            g2.dispose();
        }
    }

    /** Simple line graph of per-step rewards for the current episode + episode totals. */
    private static class RewardGraphPanel extends JPanel {
        private final List<Double> stepRewards = new ArrayList<>();
        private final List<Double> episodeTotals = new ArrayList<>();

        RewardGraphPanel() {
            setPreferredSize(new Dimension(320, 160));
            setBackground(new Color(28, 32, 40));
            setBorder(BorderFactory.createTitledBorder(
                    BorderFactory.createLineBorder(new Color(70, 80, 100)),
                    "Learning progress (rewards)"
            ));
        }

        void clearEpisodeRewards() {
            stepRewards.clear();
            repaint();
        }

        void addStepReward(double reward) {
            stepRewards.add(reward);
            repaint();
        }

        void commitEpisode(double total) {
            episodeTotals.add(total);
            repaint();
        }

        @Override
        protected void paintComponent(Graphics g) {
            super.paintComponent(g);
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);

            int w = getWidth() - 24;
            int h = getHeight() - 40;
            int ox = 12;
            int oy = 24;

            g2.setColor(new Color(50, 56, 68));
            g2.drawRect(ox, oy, w, h);

            List<Double> data = stepRewards.isEmpty() ? episodeTotals : stepRewards;
            if (data.size() >= 2) {
                double min = data.stream().mapToDouble(Double::doubleValue).min().orElse(0);
                double max = data.stream().mapToDouble(Double::doubleValue).max().orElse(1);
                if (Math.abs(max - min) < 1e-6) {
                    max = min + 1;
                }
                g2.setColor(new Color(100, 200, 255));
                int prevX = ox;
                int prevY = oy + h / 2;
                for (int i = 0; i < data.size(); i++) {
                    double v = data.get(i);
                    int x = ox + (int) Math.round(i * (w / (double) Math.max(1, data.size() - 1)));
                    int y = oy + h - (int) Math.round(((v - min) / (max - min)) * h);
                    if (i > 0) {
                        g2.drawLine(prevX, prevY, x, y);
                    }
                    prevX = x;
                    prevY = y;
                }
            }

            g2.setColor(new Color(180, 190, 200));
            g2.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 11));
            String caption = stepRewards.isEmpty()
                    ? "Episode totals"
                    : "Step rewards (current episode)";
            g2.drawString(caption, ox, getHeight() - 8);
            g2.dispose();
        }
    }
}
