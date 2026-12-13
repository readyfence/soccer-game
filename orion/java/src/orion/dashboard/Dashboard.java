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
        rewardLabel = statLabel("Total reward: 0.0");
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
            rewardLabel.setText("Total reward: 0.0");
            graphPanel.clearEpisodeRewards();
            appendLog("Episode " + episode + " — " + (message == null || message.isBlank() ? "reset" : message));
        });
    }

    public void endEpisode(int episode, int steps, double totalReward, boolean reachedExit) {
        SwingUtilities.invokeLater(() -> {
            if (reachedExit) {
                appendLog(String.format(
                        "ORION GOT THROUGH OK — episode %d in %d steps (reward %.1f)",
                        episode, steps, totalReward
                ));
            } else {
                appendLog(String.format("Episode %d ended in %d steps (no exit, reward %.1f)", episode, steps, totalReward));
            }
            graphPanel.commitEpisode(totalReward);
        });
    }

    public void recordReward(double reward) {
        SwingUtilities.invokeLater(() -> graphPanel.addStepReward(reward));
    }

    public void refresh(Maze maze, Robot robot, OccupancyMap map, int step, double totalReward, String lastCommand) {
        refresh(maze, robot, map, step, totalReward, lastCommand, 0.0, 0, 0);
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
        // Copy primitive state so the EDT paint does not race the mission thread.
        final int rx = robot.getX();
        final int ry = robot.getY();
        final char heading = robot.getHeading();
        final int visited = map.getVisitedCount();
        final OccupancyMap.CellState[][] snapshot = copyMap(map);

        SwingUtilities.invokeLater(() -> {
            stepLabel.setText("Step: " + step);
            rewardLabel.setText(String.format("Total reward: %.1f", totalReward));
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

    /** Draws the true maze walls lightly, explored cells boldly, and the robot. */
    private static class MazePanel extends JPanel {
        private Maze maze;
        private OccupancyMap.CellState[][] known;
        private OccupancyMap occupancy;
        private int mapW;
        private int mapH;
        private int robotX;
        private int robotY;
        private char heading = 'E';

        MazePanel() {
            setPreferredSize(new Dimension(420, 420));
            setBackground(new Color(24, 28, 36));
            setBorder(BorderFactory.createTitledBorder(
                    BorderFactory.createLineBorder(new Color(70, 80, 100)),
                    "Maze"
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
            int pad = 16;
            int size = Math.min((getWidth() - pad * 2) / cols, (getHeight() - pad * 2) / rows);
            int originX = (getWidth() - size * cols) / 2;
            int originY = (getHeight() - size * rows) / 2;

            for (int y = 0; y < rows; y++) {
                for (int x = 0; x < cols; x++) {
                    int px = originX + x * size;
                    int py = originY + y * size;

                    // Bold, high-contrast walls so beginners can spot barriers instantly.
                    if (maze.isWall(x, y)) {
                        g2.setColor(new Color(18, 18, 22));
                        g2.fillRect(px, py, size, size);
                        // Brick-style hatch for extra wall identity.
                        g2.setColor(new Color(70, 70, 78));
                        int brick = Math.max(4, size / 4);
                        for (int by = py; by < py + size; by += brick) {
                            g2.drawLine(px, by, px + size - 1, by);
                        }
                        for (int bx = px; bx < px + size; bx += brick * 2) {
                            g2.drawLine(bx, py, bx, py + size - 1);
                        }
                        g2.setColor(new Color(210, 210, 220));
                        g2.setStroke(new java.awt.BasicStroke(Math.max(2f, size / 10f)));
                        g2.drawRect(px + 1, py + 1, size - 3, size - 3);
                    } else if (maze.isExit(x, y)) {
                        g2.setColor(new Color(34, 140, 70));
                        g2.fillRect(px, py, size, size);
                        g2.setColor(new Color(180, 255, 200));
                        g2.setFont(new Font(Font.SANS_SERIF, Font.BOLD, Math.max(10, size / 2)));
                        g2.drawString("E", px + size / 3, py + (int) (size * 0.68));
                    } else {
                        g2.setColor(new Color(235, 235, 230));
                        g2.fillRect(px, py, size, size);
                    }

                    // Explored overlay from ORION's map (never hide bold walls).
                    if (!maze.isWall(x, y) && known != null && y < mapH && x < mapW) {
                        OccupancyMap.CellState state = known[y][x];
                        if (state == OccupancyMap.CellState.OPEN) {
                            g2.setColor(new Color(70, 140, 220, 90));
                            g2.fillRect(px, py, size, size);
                        } else if (state == OccupancyMap.CellState.EXIT) {
                            g2.setColor(new Color(80, 200, 120, 100));
                            g2.fillRect(px, py, size, size);
                        }
                    }

                    if (!maze.isWall(x, y) && occupancy != null && occupancy.wasVisited(x, y)) {
                        g2.setColor(new Color(240, 180, 40, 140));
                        g2.fillOval(px + size / 3, py + size / 3, size / 3, size / 3);
                    }

                    if (!maze.isWall(x, y)) {
                        g2.setColor(new Color(160, 160, 160));
                        g2.setStroke(new java.awt.BasicStroke(1f));
                        g2.drawRect(px, py, size, size);
                    }
                }
            }

            // Robot as a bright yellow "dot" with a small heading mark.
            int rx = originX + robotX * size;
            int ry = originY + robotY * size;
            int inset = Math.max(4, size / 5);
            g2.setColor(new Color(255, 220, 40));
            g2.fillOval(rx + inset, ry + inset, size - inset * 2, size - inset * 2);
            g2.setColor(new Color(30, 30, 30));
            g2.drawOval(rx + inset, ry + inset, size - inset * 2, size - inset * 2);
            int cx = rx + size / 2;
            int cy = ry + size / 2;
            int nx = cx;
            int ny = cy;
            int tip = Math.max(5, size / 4);
            switch (heading) {
                case 'N' -> ny = cy - tip;
                case 'E' -> nx = cx + tip;
                case 'S' -> ny = cy + tip;
                case 'W' -> nx = cx - tip;
                default -> {
                }
            }
            g2.setColor(new Color(20, 20, 20));
            g2.fillOval(nx - 3, ny - 3, 6, 6);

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
                    "Rewards"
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
