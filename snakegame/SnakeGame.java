import javax.swing.*;
import java.awt.*;
import java.awt.event.*;
import java.io.*;
import java.util.ArrayList;
import java.util.Random;
import javax.sound.sampled.*;

/**
 * SnakeGame - jogo da cobrinha em Java Swing.
 *
 * Compilar: javac SnakeGame.java
 * Executar: java SnakeGame
 *
 * Os sons são opcionais. Se quiseres utilizá-los, cria a pasta "sounds"
 * ao lado do ficheiro e coloca nela:
 * eat.wav, gameover.wav, levelup.wav, special.wav, background.wav
 */
public class SnakeGame extends JPanel implements ActionListener {

    private static final int CELL = 25;
    private static final int COLS = 24;
    private static final int ROWS = 24;
    private static final int BOARD_W = COLS * CELL;
    private static final int BOARD_H = ROWS * CELL;
    private static final int SIDE_W = 190;
    private static final int TIMER_DELAY = 115;
    private static final int MAX_LEVEL = 12;
    private static final String HIGH_SCORE_FILE = "snake_highscore.txt";

    private enum Screen { MENU, PLAYING, PAUSED, GAME_OVER }
    private enum Difficulty {
        EASY("Fácil", 145, 0.88),
        NORMAL("Normal", 115, 1.0),
        HARD("Difícil", 85, 1.15);

        final String label;
        final int delay;
        final double multiplier;

        Difficulty(String label, int delay, double multiplier) {
            this.label = label;
            this.delay = delay;
            this.multiplier = multiplier;
        }
    }

    private final Random random = new Random();
    private final Timer timer;
    private final int[] snakeX = new int[COLS * ROWS];
    private final int[] snakeY = new int[COLS * ROWS];
    private final ArrayList<Point> obstacles = new ArrayList<Point>();

    private int bodyParts;
    private int applesEaten;
    private int highScore;
    private int level;
    private int appleX;
    private int appleY;
    private int specialX = -1;
    private int specialY = -1;

    private char direction = 'R';
    private char nextDirection = 'R';
    private boolean obstaclesEnabled;
    private boolean specialActive;
    private long specialExpiresAt;
    private long lastSpecialSpawnScore = -1;
    private Screen screen = Screen.MENU;
    private Difficulty difficulty = Difficulty.NORMAL;
    private boolean musicEnabled = true;

    private Clip backgroundMusic;
    private Clip eatSound;
    private Clip gameOverSound;
    private Clip levelUpSound;
    private Clip specialSound;

    public SnakeGame() {
        setPreferredSize(new Dimension(BOARD_W + SIDE_W, BOARD_H));
        setBackground(new Color(10, 14, 20));
        setFocusable(true);

        timer = new Timer(TIMER_DELAY, this);
        loadHighScore();
        loadSounds();
        installKeyBindings();
    }

    private void installKeyBindings() {
        bindKey("pressed ENTER", "start", new AbstractAction() {
            public void actionPerformed(ActionEvent e) {
                if (screen == Screen.MENU || screen == Screen.GAME_OVER) {
                    startGame();
                }
            }
        });
        bindKey("pressed SPACE", "pause", new AbstractAction() {
            public void actionPerformed(ActionEvent e) {
                togglePause();
            }
        });
        bindKey("pressed P", "pauseP", new AbstractAction() {
            public void actionPerformed(ActionEvent e) {
                togglePause();
            }
        });
        bindKey("pressed R", "restart", new AbstractAction() {
            public void actionPerformed(ActionEvent e) {
                if (screen != Screen.MENU) startGame();
            }
        });
        bindKey("pressed O", "obstacles", new AbstractAction() {
            public void actionPerformed(ActionEvent e) {
                if (screen == Screen.PLAYING || screen == Screen.PAUSED) {
                    obstaclesEnabled = !obstaclesEnabled;
                    if (obstaclesEnabled) createObstacles();
                    else obstacles.clear();
                    repaint();
                }
            }
        });
        bindKey("pressed M", "music", new AbstractAction() {
            public void actionPerformed(ActionEvent e) {
                toggleMusic();
            }
        });

        bindDirection("UP", 'U');
        bindDirection("W", 'U');
        bindDirection("DOWN", 'D');
        bindDirection("S", 'D');
        bindDirection("LEFT", 'L');
        bindDirection("A", 'L');
        bindDirection("RIGHT", 'R');
        bindDirection("D", 'R');

        bindKey("pressed 1", "easy", new AbstractAction() {
            public void actionPerformed(ActionEvent e) {
                if (screen == Screen.MENU) difficulty = Difficulty.EASY;
                repaint();
            }
        });
        bindKey("pressed 2", "normal", new AbstractAction() {
            public void actionPerformed(ActionEvent e) {
                if (screen == Screen.MENU) difficulty = Difficulty.NORMAL;
                repaint();
            }
        });
        bindKey("pressed 3", "hard", new AbstractAction() {
            public void actionPerformed(ActionEvent e) {
                if (screen == Screen.MENU) difficulty = Difficulty.HARD;
                repaint();
            }
        });
    }

    private void bindDirection(String key, final char newDirection) {
        bindKey("pressed " + key, "direction" + key, new AbstractAction() {
            public void actionPerformed(ActionEvent e) {
                if (screen != Screen.PLAYING) return;
                if (newDirection == 'U' && direction != 'D') nextDirection = 'U';
                if (newDirection == 'D' && direction != 'U') nextDirection = 'D';
                if (newDirection == 'L' && direction != 'R') nextDirection = 'L';
                if (newDirection == 'R' && direction != 'L') nextDirection = 'R';
            }
        });
    }

    private void bindKey(String keyStroke, String name, Action action) {
        getInputMap(WHEN_IN_FOCUSED_WINDOW).put(KeyStroke.getKeyStroke(keyStroke), name);
        getActionMap().put(name, action);
    }

    private void startGame() {
        timer.stop();
        bodyParts = 5;
        applesEaten = 0;
        level = 1;
        direction = 'R';
        nextDirection = 'R';
        specialActive = false;
        lastSpecialSpawnScore = -1;
        obstacles.clear();

        int startX = COLS / 2;
        int startY = ROWS / 2;
        for (int i = 0; i < bodyParts; i++) {
            snakeX[i] = (startX - i) * CELL;
            snakeY[i] = startY * CELL;
        }

        screen = Screen.PLAYING;
        createApple();
        if (obstaclesEnabled) createObstacles();
        timer.setDelay(currentDelay());
        timer.start();
        startMusic();
        repaint();
    }

    private void togglePause() {
        if (screen == Screen.PLAYING) {
            screen = Screen.PAUSED;
            timer.stop();
            if (backgroundMusic != null) backgroundMusic.stop();
        } else if (screen == Screen.PAUSED) {
            screen = Screen.PLAYING;
            timer.start();
            startMusic();
        }
        repaint();
    }

    private int currentDelay() {
        double levelFactor = 1.0 + (level - 1) * 0.10;
        return Math.max(42, (int) (difficulty.delay / levelFactor));
    }

    private void createApple() {
        Point p = randomFreeCell();
        appleX = p.x;
        appleY = p.y;
    }

    private Point randomFreeCell() {
        ArrayList<Point> free = new ArrayList<Point>();
        for (int row = 0; row < ROWS; row++) {
            for (int col = 0; col < COLS; col++) {
                Point p = new Point(col * CELL, row * CELL);
                if (!isOnSnake(p.x, p.y) && !isObstacle(p.x, p.y)
                        && !(specialActive && p.x == specialX && p.y == specialY)) {
                    free.add(p);
                }
            }
        }
        if (free.isEmpty()) return new Point(-CELL, -CELL);
        return free.get(random.nextInt(free.size()));
    }

    private boolean isOnSnake(int px, int py) {
        for (int i = 0; i < bodyParts; i++) {
            if (snakeX[i] == px && snakeY[i] == py) return true;
        }
        return false;
    }

    private boolean isObstacle(int px, int py) {
        for (Point p : obstacles) {
            if (p.x == px && p.y == py) return true;
        }
        return false;
    }

    private void createObstacles() {
        obstacles.clear();
        int count = Math.min(3 + level, 18);
        int attempts = 0;
        while (obstacles.size() < count && attempts < 1500) {
            attempts++;
            int px = random.nextInt(COLS) * CELL;
            int py = random.nextInt(ROWS) * CELL;
            if (isOnSnake(px, py) || (px == appleX && py == appleY)
                    || (px == snakeX[0] + 2 * CELL && py == snakeY[0])) {
                continue;
            }
            if (!isObstacle(px, py)) obstacles.add(new Point(px, py));
        }
    }

    private void spawnSpecialApple() {
        Point p = randomFreeCell();
        if (p.x >= 0) {
            specialX = p.x;
            specialY = p.y;
            specialActive = true;
            specialExpiresAt = System.currentTimeMillis() + 5000L;
            lastSpecialSpawnScore = applesEaten;
        }
    }

    private void updateGame() {
        direction = nextDirection;

        for (int i = bodyParts - 1; i > 0; i--) {
            snakeX[i] = snakeX[i - 1];
            snakeY[i] = snakeY[i - 1];
        }

        switch (direction) {
            case 'U': snakeY[0] -= CELL; break;
            case 'D': snakeY[0] += CELL; break;
            case 'L': snakeX[0] -= CELL; break;
            case 'R': snakeX[0] += CELL; break;
            default: break;
        }

        // Atravessar as extremidades do tabuleiro.
        if (snakeX[0] < 0) snakeX[0] = BOARD_W - CELL;
        if (snakeX[0] >= BOARD_W) snakeX[0] = 0;
        if (snakeY[0] < 0) snakeY[0] = BOARD_H - CELL;
        if (snakeY[0] >= BOARD_H) snakeY[0] = 0;

        checkCollisions();
        if (screen != Screen.PLAYING) return;

        if (snakeX[0] == appleX && snakeY[0] == appleY) {
            bodyParts++;
            applesEaten++;
            playSound(eatSound);
            createApple();

            if (applesEaten % 5 == 0) {
                level = Math.min(MAX_LEVEL, 1 + applesEaten / 5);
                timer.setDelay(currentDelay());
                playSound(levelUpSound);
                if (obstaclesEnabled) createObstacles();
            }
        }

        if (specialActive && System.currentTimeMillis() > specialExpiresAt) {
            specialActive = false;
        }

        if (specialActive && snakeX[0] == specialX && snakeY[0] == specialY) {
            bodyParts += 2;
            applesEaten += 3;
            specialActive = false;
            playSound(specialSound);
            updateHighScore();
        }

        if (applesEaten > 0 && applesEaten % 8 == 0
                && applesEaten != lastSpecialSpawnScore && !specialActive) {
            spawnSpecialApple();
        }

        updateHighScore();
    }

    private void checkCollisions() {
        // A cabeça pode ocupar a antiga posição da cauda quando não cresce.
        for (int i = 1; i < bodyParts; i++) {
            if (snakeX[0] == snakeX[i] && snakeY[0] == snakeY[i]) {
                endGame();
                return;
            }
        }
        if (obstaclesEnabled && isObstacle(snakeX[0], snakeY[0])) {
            endGame();
        }
    }

    private void endGame() {
        screen = Screen.GAME_OVER;
        timer.stop();
        updateHighScore();
        if (backgroundMusic != null) backgroundMusic.stop();
        playSound(gameOverSound);
    }

    private void updateHighScore() {
        if (applesEaten > highScore) {
            highScore = applesEaten;
            saveHighScore();
        }
    }

    private void loadHighScore() {
        File file = new File(HIGH_SCORE_FILE);
        if (!file.exists()) return;
        try {
            BufferedReader reader = new BufferedReader(new FileReader(file));
            String line = reader.readLine();
            reader.close();
            if (line != null) highScore = Math.max(0, Integer.parseInt(line.trim()));
        } catch (Exception ex) {
            highScore = 0;
        }
    }

    private void saveHighScore() {
        try {
            BufferedWriter writer = new BufferedWriter(new FileWriter(HIGH_SCORE_FILE));
            writer.write(String.valueOf(highScore));
            writer.close();
        } catch (IOException ex) {
            System.err.println("Não foi possível guardar o recorde: " + ex.getMessage());
        }
    }

    private void loadSounds() {
        eatSound = loadSound("sounds/eat.wav");
        gameOverSound = loadSound("sounds/gameover.wav");
        levelUpSound = loadSound("sounds/levelup.wav");
        specialSound = loadSound("sounds/special.wav");
        backgroundMusic = loadSound("sounds/background.wav");
    }

    private Clip loadSound(String path) {
        File file = new File(path);
        if (!file.isFile()) return null;
        try {
            AudioInputStream stream = AudioSystem.getAudioInputStream(file);
            Clip clip = AudioSystem.getClip();
            clip.open(stream);
            stream.close();
            return clip;
        } catch (Exception ex) {
            System.err.println("Som ignorado (" + path + "): " + ex.getMessage());
            return null;
        }
    }

    private void playSound(Clip clip) {
        if (clip == null) return;
        if (clip.isRunning()) clip.stop();
        clip.setFramePosition(0);
        clip.start();
    }

    private void startMusic() {
        if (musicEnabled && backgroundMusic != null && !backgroundMusic.isRunning()) {
            backgroundMusic.loop(Clip.LOOP_CONTINUOUSLY);
        }
    }

    private void toggleMusic() {
        musicEnabled = !musicEnabled;
        if (backgroundMusic != null) {
            if (musicEnabled) startMusic();
            else backgroundMusic.stop();
        }
        repaint();
    }

    @Override
    public void actionPerformed(ActionEvent e) {
        if (screen == Screen.PLAYING) updateGame();
        repaint();
    }

    @Override
    protected void paintComponent(Graphics g) {
        super.paintComponent(g);
        Graphics2D g2 = (Graphics2D) g.create();
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        drawBoard(g2);
        drawSidebar(g2);

        if (screen == Screen.MENU) drawMenu(g2);
        if (screen == Screen.PAUSED) drawOverlay(g2, "PAUSADO", "Carrega em P ou ESPAÇO para continuar");
        if (screen == Screen.GAME_OVER) drawGameOver(g2);

        g2.dispose();
    }

    private void drawBoard(Graphics2D g) {
        g.setColor(new Color(13, 19, 27));
        g.fillRect(0, 0, BOARD_W, BOARD_H);

        g.setColor(new Color(25, 35, 43));
        for (int x = 0; x <= BOARD_W; x += CELL) g.drawLine(x, 0, x, BOARD_H);
        for (int y = 0; y <= BOARD_H; y += CELL) g.drawLine(0, y, BOARD_W, y);

        for (Point p : obstacles) {
            g.setColor(new Color(225, 130, 42));
            g.fillRoundRect(p.x + 2, p.y + 2, CELL - 4, CELL - 4, 7, 7);
            g.setColor(new Color(255, 190, 90));
            g.drawRoundRect(p.x + 2, p.y + 2, CELL - 4, CELL - 4, 7, 7);
        }

        drawApple(g, appleX, appleY, new Color(255, 75, 85));
        if (specialActive) {
            drawApple(g, specialX, specialY, new Color(255, 220, 65));
            long remaining = Math.max(0, specialExpiresAt - System.currentTimeMillis());
            g.setFont(new Font("SansSerif", Font.BOLD, 11));
            g.setColor(Color.WHITE);
            g.drawString(String.valueOf((remaining + 999) / 1000) + "s", specialX + 4, specialY - 3);
        }

        for (int i = bodyParts - 1; i >= 0; i--) {
            int inset = i == 0 ? 1 : 3;
            if (i == 0) {
                g.setColor(new Color(93, 255, 133));
                g.fillRoundRect(snakeX[i] + inset, snakeY[i] + inset,
                        CELL - inset * 2, CELL - inset * 2, 10, 10);
                drawEyes(g);
            } else {
                int green = Math.max(105, 220 - i * 3);
                g.setColor(new Color(25, green, 95));
                g.fillRoundRect(snakeX[i] + inset, snakeY[i] + inset,
                        CELL - inset * 2, CELL - inset * 2, 8, 8);
            }
        }
    }

    private void drawApple(Graphics2D g, int px, int py, Color color) {
        g.setColor(new Color(color.getRed(), color.getGreen(), color.getBlue(), 55));
        g.fillOval(px - 3, py - 3, CELL + 6, CELL + 6);
        g.setColor(color);
        g.fillOval(px + 3, py + 4, CELL - 6, CELL - 7);
        g.setColor(new Color(255, 255, 255, 170));
        g.fillOval(px + 8, py + 7, 4, 4);
        g.setColor(new Color(90, 190, 100));
        g.drawLine(px + 13, py + 5, px + 16, py + 1);
    }

    private void drawEyes(Graphics2D g) {
        g.setColor(new Color(8, 25, 16));
        if (direction == 'R') {
            g.fillOval(snakeX[0] + 16, snakeY[0] + 6, 4, 4);
            g.fillOval(snakeX[0] + 16, snakeY[0] + 15, 4, 4);
        } else if (direction == 'L') {
            g.fillOval(snakeX[0] + 5, snakeY[0] + 6, 4, 4);
            g.fillOval(snakeX[0] + 5, snakeY[0] + 15, 4, 4);
        } else if (direction == 'U') {
            g.fillOval(snakeX[0] + 6, snakeY[0] + 5, 4, 4);
            g.fillOval(snakeX[0] + 15, snakeY[0] + 5, 4, 4);
        } else {
            g.fillOval(snakeX[0] + 6, snakeY[0] + 16, 4, 4);
            g.fillOval(snakeX[0] + 15, snakeY[0] + 16, 4, 4);
        }
    }

    private void drawSidebar(Graphics2D g) {
        int x = BOARD_W;
        g.setColor(new Color(19, 27, 37));
        g.fillRect(x, 0, SIDE_W, BOARD_H);
        g.setColor(new Color(42, 57, 68));
        g.drawLine(x, 0, x, BOARD_H);

        g.setFont(new Font("SansSerif", Font.BOLD, 22));
        g.setColor(new Color(100, 255, 145));
        g.drawString("SNAKE", x + 22, 45);
        g.setFont(new Font("SansSerif", Font.PLAIN, 11));
        g.setColor(new Color(150, 170, 180));
        g.drawString("NEON ARCADE", x + 23, 64);

        drawStat(g, "PONTUAÇÃO", String.valueOf(applesEaten), 105);
        drawStat(g, "RECORDE", String.valueOf(highScore), 170);
        drawStat(g, "NÍVEL", String.valueOf(level), 235);
        drawStat(g, "DIFICULDADE", difficulty.label, 300);

        g.setColor(new Color(100, 255, 145));
        g.setFont(new Font("SansSerif", Font.BOLD, 12));
        g.drawString("CONTROLOS", x + 20, 380);
        g.setColor(new Color(190, 202, 210));
        g.setFont(new Font("SansSerif", Font.PLAIN, 11));
        g.drawString("Setas / WASD  Mover", x + 20, 402);
        g.drawString("P / ESPAÇO   Pausar", x + 20, 422);
        g.drawString("O            Obstáculos", x + 20, 442);
        g.drawString("M            Música", x + 20, 462);
        g.drawString("R            Reiniciar", x + 20, 482);

        g.setColor(musicEnabled ? new Color(100, 255, 145) : new Color(255, 150, 120));
        g.drawString("Música: " + (musicEnabled ? "LIGADA" : "DESLIGADA"), x + 20, 535);
        g.setColor(obstaclesEnabled ? new Color(255, 190, 90) : new Color(150, 170, 180));
        g.drawString("Obstáculos: " + (obstaclesEnabled ? "LIGADOS" : "DESLIGADOS"), x + 20, 555);
    }

    private void drawStat(Graphics2D g, String label, String value, int y) {
        g.setFont(new Font("SansSerif", Font.BOLD, 10));
        g.setColor(new Color(130, 150, 160));
        g.drawString(label, BOARD_W + 20, y);
        g.setFont(new Font("SansSerif", Font.BOLD, 25));
        g.setColor(Color.WHITE);
        g.drawString(value, BOARD_W + 20, y + 29);
    }

    private void drawMenu(Graphics2D g) {
        g.setColor(new Color(0, 0, 0, 185));
        g.fillRoundRect(75, 150, 450, 300, 22, 22);
        g.setColor(new Color(100, 255, 145));
        g.setFont(new Font("SansSerif", Font.BOLD, 42));
        centerText(g, "SNAKE GAME", 220);
        g.setColor(Color.WHITE);
        g.setFont(new Font("SansSerif", Font.PLAIN, 17));
        centerText(g, "Come a maçã, cresce e evita o teu corpo.", 270);
        g.setColor(new Color(100, 255, 145));
        g.setFont(new Font("SansSerif", Font.BOLD, 18));
        centerText(g, "ENTER - COMEÇAR", 330);
        g.setColor(new Color(210, 220, 225));
        g.setFont(new Font("SansSerif", Font.PLAIN, 14));
        centerText(g, "Dificuldade: 1 Fácil   2 Normal   3 Difícil", 375);
        centerText(g, "Recorde: " + highScore, 410);
    }

    private void drawOverlay(Graphics2D g, String title, String subtitle) {
        g.setColor(new Color(0, 0, 0, 185));
        g.fillRect(0, 0, BOARD_W, BOARD_H);
        g.setColor(new Color(100, 255, 145));
        g.setFont(new Font("SansSerif", Font.BOLD, 46));
        centerText(g, title, BOARD_H / 2 - 10);
        g.setColor(Color.WHITE);
        g.setFont(new Font("SansSerif", Font.PLAIN, 16));
        centerText(g, subtitle, BOARD_H / 2 + 30);
    }

    private void drawGameOver(Graphics2D g) {
        g.setColor(new Color(0, 0, 0, 195));
        g.fillRect(0, 0, BOARD_W, BOARD_H);
        g.setColor(new Color(255, 90, 100));
        g.setFont(new Font("SansSerif", Font.BOLD, 48));
        centerText(g, "FIM DE JOGO", BOARD_H / 2 - 65);
        g.setColor(Color.WHITE);
        g.setFont(new Font("SansSerif", Font.BOLD, 22));
        centerText(g, "Pontuação: " + applesEaten, BOARD_H / 2 - 15);
        g.setColor(new Color(255, 220, 90));
        g.setFont(new Font("SansSerif", Font.BOLD, 17));
        centerText(g, "Recorde: " + highScore, BOARD_H / 2 + 25);
        g.setColor(Color.WHITE);
        g.setFont(new Font("SansSerif", Font.PLAIN, 15));
        centerText(g, "ENTER ou R - Jogar novamente", BOARD_H / 2 + 80);
        centerText(g, "M - Música", BOARD_H / 2 + 110);
    }

    private void centerText(Graphics2D g, String text, int y) {
        FontMetrics fm = g.getFontMetrics();
        g.drawString(text, (BOARD_W - fm.stringWidth(text)) / 2, y);
    }

    public static void main(String[] args) {
        SwingUtilities.invokeLater(new Runnable() {
            public void run() {
                JFrame frame = new JFrame("Snake Game - Neon Arcade");
                SnakeGame game = new SnakeGame();
                frame.setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
                frame.setResizable(false);
                frame.add(game);
                frame.pack();
                frame.setLocationRelativeTo(null);
                frame.setVisible(true);
            }
        });
    }
}
