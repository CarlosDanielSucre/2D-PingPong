package game.pingpong;

import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.SourceDataLine;
import javax.swing.JPanel;
import javax.swing.Timer;
import java.awt.AlphaComposite;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.GradientPaint;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RadialGradientPaint;
import java.awt.RenderingHints;
import java.awt.event.KeyEvent;
import java.awt.event.KeyListener;
import java.awt.geom.Point2D;
import java.awt.image.BufferedImage;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Random;

/**
 * Turbo Pong '97 - a Pong game with a 90s arcade look.
 * <p>
 * Features: CPU opponent with 3 difficulty levels, scoreboard, serve countdown,
 * angle-based paddle bounces, speed ramp-up, particles, screen shake,
 * CRT scanlines and chiptune-style beeps.
 */
public class SimpleGame extends JPanel implements KeyListener {

    // ------------------------------------------------------------------ layout
    public static final int WIDTH = 800;
    public static final int HEIGHT = 600;
    private static final int HUD_HEIGHT = 100;
    private static final int WALL = 4;
    private static final int TOP_LIMIT = HUD_HEIGHT + WALL;
    private static final int BOTTOM_LIMIT = HEIGHT - WALL;
    private static final int MID_Y = (TOP_LIMIT + BOTTOM_LIMIT) / 2;

    // ---------------------------------------------------------------- gameplay
    private static final int PADDLE_W = 14;
    private static final int PADDLE_H = 90;
    private static final int PLAYER_X = 24;
    private static final int CPU_X = WIDTH - 24 - PADDLE_W;
    private static final int PLAYER_SPEED = 6;
    private static final int BALL_SIZE = 14;
    private static final double BALL_START_SPEED = 6.0;
    private static final double BALL_MAX_SPEED = 13.0;
    private static final double MAX_BOUNCE_ANGLE = Math.toRadians(55);
    private static final int WIN_SCORE = 7;
    private static final int SERVE_FRAMES = 150; // 3 seconds at ~60 FPS

    // ------------------------------------------------------------------ colors
    private static final Color GRASS_A = new Color(34, 139, 34);
    private static final Color GRASS_B = new Color(28, 120, 30);
    private static final Color PLAYER_COLOR = new Color(255, 214, 10);
    private static final Color CPU_COLOR = new Color(255, 45, 140);
    private static final Color CYAN = new Color(0, 230, 255);
    private static final Color PANEL_BG = new Color(10, 6, 30);
    private static final Color GRAY = new Color(150, 150, 175);

    private enum State { TITLE, SERVE, PLAYING, PAUSED, GAME_OVER }

    private enum Difficulty {
        EASY("EASY", 3.4, 70),
        NORMAL("NORMAL", 4.6, 40),
        HARD("HARD", 5.8, 15);

        final String label;
        final double speed;  // CPU paddle speed (px/frame)
        final double error;  // max aiming error (px)

        Difficulty(String label, double speed, double error) {
            this.label = label;
            this.speed = speed;
            this.error = error;
        }
    }

    private static final class Particle {
        double x, y, vx, vy;
        int life;
        final int maxLife;
        final Color color;

        Particle(double x, double y, double vx, double vy, int life, Color color) {
            this.x = x;
            this.y = y;
            this.vx = vx;
            this.vy = vy;
            this.life = life;
            this.maxLife = life;
            this.color = color;
        }
    }

    // ------------------------------------------------------------------- state
    private State state = State.TITLE;
    private Difficulty difficulty = Difficulty.NORMAL;

    private double playerY, cpuY;
    private boolean up, down;

    private double ballX, ballY, ballVx, ballVy, ballSpeed;
    private final ArrayDeque<double[]> trail = new ArrayDeque<>();

    private int playerScore, cpuScore;
    private boolean playerWon;
    private int serveTimer, serveDir = 1;
    private double aimOffset;

    private int tick, shake;
    private boolean soundOn = true;

    private final List<Particle> particles = new ArrayList<>();
    private final Random rng = new Random();
    private final Timer timer;
    private BufferedImage crtOverlay;

    public SimpleGame() {
        setPreferredSize(new Dimension(WIDTH, HEIGHT));
        setBackground(new Color(8, 4, 28));
        setFocusable(true);
        addKeyListener(this);

        playerY = cpuY = MID_Y - PADDLE_H / 2.0;
        centerBall();

        // Swing timer: update + repaint always run on the Event Dispatch Thread.
        timer = new Timer(16, e -> {
            update();
            repaint();
        });
    }

    /** Starts the game loop (~60 FPS). Call after the window is visible. */
    public void start() {
        requestFocusInWindow();
        timer.start();
    }

    // ------------------------------------------------------------------- logic
    private void startMatch() {
        playerScore = 0;
        cpuScore = 0;
        playerY = cpuY = MID_Y - PADDLE_H / 2.0;
        centerBall();
        serveDir = rng.nextBoolean() ? 1 : -1;
        serveTimer = SERVE_FRAMES;
        state = State.SERVE;
        beep(523, 90);
    }

    private void centerBall() {
        ballX = WIDTH / 2.0 - BALL_SIZE / 2.0;
        ballY = MID_Y - BALL_SIZE / 2.0;
        ballVx = 0;
        ballVy = 0;
        ballSpeed = BALL_START_SPEED;
        trail.clear();
    }

    private void launchBall() {
        double angle = (rng.nextDouble() - 0.5) * Math.toRadians(50);
        ballVx = serveDir * ballSpeed * Math.cos(angle);
        ballVy = ballSpeed * Math.sin(angle);
        aimOffset = (rng.nextDouble() * 2 - 1) * difficulty.error;
        state = State.PLAYING;
    }

    private void update() {
        tick++;
        if (shake > 0) shake--;
        updateParticles();

        if (state == State.SERVE) {
            movePlayer();
            moveCpuTowards(MID_Y - PADDLE_H / 2.0, difficulty.speed * 0.6);
            if (--serveTimer <= 0) launchBall();
        } else if (state == State.PLAYING) {
            movePlayer();
            updateCpu();
            updateBall();
        }
    }

    private void movePlayer() {
        if (up) playerY -= PLAYER_SPEED;
        if (down) playerY += PLAYER_SPEED;
        // Wall collision: always applied here, never in the input handler.
        playerY = Math.max(TOP_LIMIT, Math.min(playerY, BOTTOM_LIMIT - PADDLE_H));
    }

    private void updateCpu() {
        if (ballVx > 0) {
            // Ball is coming: follow it (with a limited speed and a bit of aiming error).
            double target = ballY + BALL_SIZE / 2.0 - PADDLE_H / 2.0 + aimOffset;
            moveCpuTowards(target, difficulty.speed);
        } else {
            // Ball going away: drift back to the middle.
            moveCpuTowards(MID_Y - PADDLE_H / 2.0, difficulty.speed * 0.5);
        }
    }

    private void moveCpuTowards(double target, double maxStep) {
        double diff = target - cpuY;
        cpuY += Math.max(-maxStep, Math.min(maxStep, diff));
        cpuY = Math.max(TOP_LIMIT, Math.min(cpuY, BOTTOM_LIMIT - PADDLE_H));
    }

    private void updateBall() {
        trail.addFirst(new double[]{ballX, ballY});
        while (trail.size() > 7) trail.removeLast();

        ballX += ballVx;
        ballY += ballVy;

        // Top and bottom walls
        if (ballY < TOP_LIMIT) {
            ballY = TOP_LIMIT;
            ballVy = -ballVy;
            wallHit();
        } else if (ballY + BALL_SIZE > BOTTOM_LIMIT) {
            ballY = BOTTOM_LIMIT - BALL_SIZE;
            ballVy = -ballVy;
            wallHit();
        }

        // Paddles (the direction check avoids the ball getting stuck inside a paddle)
        if (ballVx < 0 && overlaps(PLAYER_X, playerY)) {
            bounceOffPaddle(PLAYER_X, playerY, 1);
        } else if (ballVx > 0 && overlaps(CPU_X, cpuY)) {
            bounceOffPaddle(CPU_X, cpuY, -1);
        }

        // Goals
        if (ballX + BALL_SIZE < 0) {
            pointScored(false);
        } else if (ballX > WIDTH) {
            pointScored(true);
        }
    }

    private boolean overlaps(int px, double py) {
        return ballX < px + PADDLE_W && ballX + BALL_SIZE > px
                && ballY < py + PADDLE_H && ballY + BALL_SIZE > py;
    }

    private void bounceOffPaddle(int px, double py, int dir) {
        // Where the ball hit the paddle decides the bounce angle (-1 top ... +1 bottom).
        double rel = ((ballY + BALL_SIZE / 2.0) - (py + PADDLE_H / 2.0)) / (PADDLE_H / 2.0);
        rel = Math.max(-1, Math.min(1, rel));
        double angle = rel * MAX_BOUNCE_ANGLE;

        ballSpeed = Math.min(ballSpeed + 0.6, BALL_MAX_SPEED);
        ballVx = dir * ballSpeed * Math.cos(angle);
        ballVy = ballSpeed * Math.sin(angle);
        ballX = dir > 0 ? px + PADDLE_W : px - BALL_SIZE; // push the ball out of the paddle

        shake = 4;
        burst(ballX + BALL_SIZE / 2.0, ballY + BALL_SIZE / 2.0, 10, dir > 0 ? PLAYER_COLOR : CPU_COLOR);
        beep(dir > 0 ? 440 : 330, 50);
        if (dir > 0) aimOffset = (rng.nextDouble() * 2 - 1) * difficulty.error;
    }

    private void wallHit() {
        burst(ballX + BALL_SIZE / 2.0, ballY + BALL_SIZE / 2.0, 5, Color.WHITE);
        beep(220, 40);
    }

    private void pointScored(boolean playerScored) {
        if (playerScored) playerScore++;
        else cpuScore++;

        shake = 18;
        double gx = playerScored ? WIDTH - 8 : 8;
        double gy = Math.max(TOP_LIMIT, Math.min(ballY, BOTTOM_LIMIT));
        burst(gx, gy, 36, playerScored ? PLAYER_COLOR : CPU_COLOR);
        centerBall();

        if (playerScore >= WIN_SCORE || cpuScore >= WIN_SCORE) {
            playerWon = playerScored;
            state = State.GAME_OVER;
            beep(playerScored ? 880 : 150, 400);
        } else {
            serveDir = playerScored ? 1 : -1;
            serveTimer = SERVE_FRAMES;
            state = State.SERVE;
            beep(playerScored ? 660 : 150, 200);
        }
    }

    private void burst(double x, double y, int count, Color color) {
        for (int i = 0; i < count; i++) {
            double a = rng.nextDouble() * Math.PI * 2;
            double s = 1 + rng.nextDouble() * 4;
            particles.add(new Particle(x, y, Math.cos(a) * s, Math.sin(a) * s,
                    20 + rng.nextInt(20), color));
        }
    }

    private void updateParticles() {
        for (Iterator<Particle> it = particles.iterator(); it.hasNext(); ) {
            Particle p = it.next();
            p.x += p.vx;
            p.y += p.vy;
            p.vy += 0.15;
            if (--p.life <= 0) it.remove();
        }
    }

    private void beep(int hz, int ms) {
        if (soundOn) Sfx.beep(hz, ms);
    }

    // --------------------------------------------------------------- rendering
    @Override
    protected void paintComponent(Graphics g) {
        super.paintComponent(g);
        Graphics2D g2 = (Graphics2D) g.create();
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_OFF);

        // Everything inside the "world" shakes when something big happens.
        Graphics2D world = (Graphics2D) g2.create();
        int amp = Math.min(shake, 8) / 2;
        if (amp > 0) world.translate(rng.nextInt(2 * amp + 1) - amp, rng.nextInt(2 * amp + 1) - amp);
        drawField(world);
        drawEntities(world);
        drawHud(world);
        world.dispose();

        drawOverlay(g2);
        drawCrt(g2);
        g2.dispose();
    }

    private void drawField(Graphics2D g) {
        // Mowed-grass stripes
        for (int i = 0; i * 50 < WIDTH; i++) {
            g.setColor(i % 2 == 0 ? GRASS_A : GRASS_B);
            g.fillRect(i * 50, HUD_HEIGHT, 50, HEIGHT - HUD_HEIGHT);
        }

        // Goal lines (each side tinted with its owner's color)
        g.setColor(PLAYER_COLOR);
        g.fillRect(0, TOP_LIMIT, 5, BOTTOM_LIMIT - TOP_LIMIT);
        g.setColor(CPU_COLOR);
        g.fillRect(WIDTH - 5, TOP_LIMIT, 5, BOTTOM_LIMIT - TOP_LIMIT);

        // Field lines
        g.setColor(Color.WHITE);
        g.setStroke(new BasicStroke(3));
        g.drawLine(WIDTH / 2, TOP_LIMIT, WIDTH / 2, BOTTOM_LIMIT);
        g.drawOval(WIDTH / 2 - 60, MID_Y - 60, 120, 120);
        g.fillOval(WIDTH / 2 - 4, MID_Y - 4, 8, 8);
        g.drawRect(-3, MID_Y - 120, 130, 240);
        g.drawRect(-3, MID_Y - 50, 50, 100);
        g.drawRect(WIDTH - 127, MID_Y - 120, 130, 240);
        g.drawRect(WIDTH - 47, MID_Y - 50, 50, 100);
        g.setStroke(new BasicStroke(1));

        // Top and bottom walls (match the collision limits exactly)
        g.fillRect(0, HUD_HEIGHT, WIDTH, WALL);
        g.fillRect(0, HEIGHT - WALL, WIDTH, WALL);
    }

    private void drawEntities(Graphics2D g) {
        drawPaddle(g, PLAYER_X, (int) playerY, PLAYER_COLOR);
        drawPaddle(g, CPU_X, (int) cpuY, CPU_COLOR);

        // Ball trail
        int i = 0;
        for (double[] p : trail) {
            float alpha = 0.35f * (1f - i / (float) (trail.size() + 1));
            g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, alpha));
            g.setColor(Color.WHITE);
            int s = Math.max(4, BALL_SIZE - 1 - i);
            g.fillRect((int) p[0] + (BALL_SIZE - s) / 2, (int) p[1] + (BALL_SIZE - s) / 2, s, s);
            i++;
        }
        g.setComposite(AlphaComposite.SrcOver);

        // Ball: square, pixel-art style with shadow and highlight
        int bx = (int) ballX, by = (int) ballY;
        g.setColor(new Color(0, 0, 0, 90));
        g.fillRect(bx + 4, by + 4, BALL_SIZE, BALL_SIZE);
        g.setColor(Color.BLACK);
        g.fillRect(bx - 1, by - 1, BALL_SIZE + 2, BALL_SIZE + 2);
        g.setColor(Color.WHITE);
        g.fillRect(bx, by, BALL_SIZE, BALL_SIZE);
        g.setColor(new Color(170, 170, 190));
        g.fillRect(bx + BALL_SIZE - 3, by, 3, BALL_SIZE);
        g.fillRect(bx, by + BALL_SIZE - 3, BALL_SIZE, 3);

        // Particles
        for (Particle p : particles) {
            float alpha = Math.max(0f, Math.min(1f, p.life / (float) p.maxLife));
            g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, alpha));
            g.setColor(p.color);
            g.fillRect((int) p.x, (int) p.y, 3, 3);
        }
        g.setComposite(AlphaComposite.SrcOver);
    }

    private void drawPaddle(Graphics2D g, int x, int y, Color base) {
        g.setColor(new Color(0, 0, 0, 90));
        g.fillRect(x + 4, y + 4, PADDLE_W, PADDLE_H);
        g.setColor(Color.BLACK);
        g.fillRect(x - 2, y - 2, PADDLE_W + 4, PADDLE_H + 4);
        g.setColor(base);
        g.fillRect(x, y, PADDLE_W, PADDLE_H);
        // 90s bevel: light top-left, dark bottom-right
        g.setColor(brighten(base));
        g.fillRect(x, y, 3, PADDLE_H);
        g.fillRect(x, y, PADDLE_W, 3);
        g.setColor(base.darker().darker());
        g.fillRect(x + PADDLE_W - 3, y, 3, PADDLE_H);
        g.fillRect(x, y + PADDLE_H - 3, PADDLE_W, 3);
    }

    private static Color brighten(Color c) {
        return new Color(Math.min(255, c.getRed() + 70), Math.min(255, c.getGreen() + 70),
                Math.min(255, c.getBlue() + 70));
    }

    private void drawHud(Graphics2D g) {
        g.setPaint(new GradientPaint(0, 0, new Color(34, 18, 92), 0, HUD_HEIGHT, new Color(8, 4, 28)));
        g.fillRect(0, 0, WIDTH, HUD_HEIGHT);
        g.setPaint(null);

        // Neon underline
        g.setColor(new Color(20, 10, 50));
        g.fillRect(0, HUD_HEIGHT - 4, WIDTH, 4);
        g.setColor(CYAN);
        g.fillRect(0, HUD_HEIGHT - 6, WIDTH / 2, 2);
        g.setColor(CPU_COLOR);
        g.fillRect(WIDTH / 2, HUD_HEIGHT - 6, WIDTH / 2, 2);

        drawScorePanel(g, 20, "PLAYER", playerScore, PLAYER_COLOR);
        drawScorePanel(g, WIDTH - 260, "CPU", cpuScore, CPU_COLOR);

        text(g, "TURBO PONG '97", WIDTH / 2, 38, 20, PLAYER_COLOR, 1);
        text(g, "FIRST TO " + WIN_SCORE, WIDTH / 2, 62, 14, CYAN, 1);
        text(g, "LEVEL: " + difficulty.label, WIDTH / 2, 82, 14, GRAY, 1);
    }

    private void drawScorePanel(Graphics2D g, int x, String label, int score, Color color) {
        int y = 12, w = 240, h = 74;
        g.setColor(color);
        g.fillRect(x - 3, y - 3, w + 6, h + 6);
        g.setColor(PANEL_BG);
        g.fillRect(x, y, w, h);
        // inner bevel
        g.setColor(new Color(255, 255, 255, 40));
        g.fillRect(x, y, w, 2);
        text(g, label, x + 12, y + 26, 16, color, 0);
        text(g, String.valueOf(score), x + w - 14, y + 62, 48, Color.WHITE, 2);
    }

    private void drawOverlay(Graphics2D g) {
        int cx = WIDTH / 2;
        switch (state) {
            case TITLE:
                dim(g);
                title3d(g, "TURBO PONG", cx, 260, 80, PLAYER_COLOR, new Color(120, 20, 160));
                text(g, "'97", cx, 312, 44, CYAN, 1);

                int[] xs = {cx - 230, cx, cx + 230};
                Difficulty[] all = Difficulty.values();
                for (int i = 0; i < all.length; i++) {
                    boolean sel = all[i] == difficulty;
                    text(g, (i + 1) + " " + all[i].label, xs[i], 388, 22, sel ? PLAYER_COLOR : GRAY, 1);
                    if (sel) {
                        g.setColor(PLAYER_COLOR);
                        g.fillRect(xs[i] - 70, 396, 140, 4);
                    }
                }
                if ((tick / 30) % 2 == 0) text(g, "PRESS ENTER TO START", cx, 460, 26, Color.WHITE, 1);
                text(g, "W/S OR UP/DOWN: MOVE    P: PAUSE    M: SOUND", cx, 530, 14, GRAY, 1);
                text(g, "1/2/3 OR LEFT/RIGHT: DIFFICULTY    FIRST TO " + WIN_SCORE + " WINS", cx, 552, 14, GRAY, 1);
                break;

            case SERVE:
                text(g, "GET READY", cx, 290, 22, Color.WHITE, 1);
                text(g, String.valueOf((serveTimer - 1) / 50 + 1), cx, 400, 110, PLAYER_COLOR, 1);
                break;

            case PAUSED:
                dim(g);
                title3d(g, "PAUSED", cx, 350, 70, CYAN, new Color(20, 70, 130));
                if ((tick / 30) % 2 == 0) text(g, "PRESS P TO RESUME", cx, 420, 22, Color.WHITE, 1);
                break;

            case GAME_OVER:
                dim(g);
                if (playerWon) {
                    title3d(g, "YOU WIN!", cx, 290, 76, new Color(90, 255, 120), new Color(10, 90, 40));
                } else {
                    title3d(g, "CPU WINS", cx, 290, 76, CPU_COLOR, new Color(110, 10, 60));
                }
                text(g, playerScore + " - " + cpuScore, cx, 370, 48, Color.WHITE, 1);
                if ((tick / 30) % 2 == 0) text(g, "PRESS ENTER", cx, 450, 26, PLAYER_COLOR, 1);
                break;

            default:
                break;
        }
    }

    private void dim(Graphics2D g) {
        g.setColor(new Color(5, 0, 25, 175));
        g.fillRect(0, HUD_HEIGHT, WIDTH, HEIGHT - HUD_HEIGHT);
    }

    /** CRT look: scanlines + vignette, built once and reused. */
    private void drawCrt(Graphics2D g) {
        if (crtOverlay == null) {
            crtOverlay = new BufferedImage(WIDTH, HEIGHT, BufferedImage.TYPE_INT_ARGB);
            Graphics2D o = crtOverlay.createGraphics();
            o.setColor(new Color(0, 0, 0, 55));
            for (int y = 0; y < HEIGHT; y += 3) o.fillRect(0, y, WIDTH, 1);
            o.setPaint(new RadialGradientPaint(new Point2D.Float(WIDTH / 2f, HEIGHT / 2f), 520f,
                    new float[]{0.6f, 1f},
                    new Color[]{new Color(0, 0, 0, 0), new Color(0, 0, 0, 150)}));
            o.fillRect(0, 0, WIDTH, HEIGHT);
            o.dispose();
        }
        g.drawImage(crtOverlay, 0, 0, null);
    }

    /** Draws pixel-style text with a drop shadow. align: 0 = left, 1 = center, 2 = right. */
    private void text(Graphics2D g, String s, int x, int y, int size, Color color, int align) {
        g.setFont(new Font(Font.MONOSPACED, Font.BOLD, size));
        FontMetrics fm = g.getFontMetrics();
        int w = fm.stringWidth(s);
        int dx = align == 1 ? x - w / 2 : align == 2 ? x - w : x;
        int off = Math.max(2, size / 12);
        g.setColor(new Color(0, 0, 0, 200));
        g.drawString(s, dx + off, y + off);
        g.setColor(color);
        g.drawString(s, dx, y);
    }

    /** Big arcade title with an extruded 3D side. */
    private void title3d(Graphics2D g, String s, int cx, int y, int size, Color face, Color side) {
        g.setFont(new Font(Font.MONOSPACED, Font.BOLD, size));
        int dx = cx - g.getFontMetrics().stringWidth(s) / 2;
        g.setColor(new Color(0, 0, 0, 200));
        g.drawString(s, dx + 10, y + 10);
        g.setColor(side);
        for (int i = 8; i >= 1; i--) g.drawString(s, dx + i, y + i);
        g.setColor(face);
        g.drawString(s, dx, y);
    }

    // ------------------------------------------------------------------- input
    @Override
    public void keyPressed(KeyEvent e) {
        int code = e.getKeyCode();

        // Movement keys only toggle flags. Collision with walls happens in update().
        if (code == KeyEvent.VK_W || code == KeyEvent.VK_UP) up = true;
        if (code == KeyEvent.VK_S || code == KeyEvent.VK_DOWN) down = true;

        switch (code) {
            case KeyEvent.VK_ENTER:
                if (state == State.TITLE) startMatch();
                else if (state == State.GAME_OVER) state = State.TITLE;
                break;
            case KeyEvent.VK_P:
                if (state == State.PLAYING) state = State.PAUSED;
                else if (state == State.PAUSED) state = State.PLAYING;
                break;
            case KeyEvent.VK_M:
                soundOn = !soundOn;
                break;
            case KeyEvent.VK_ESCAPE:
                if (state != State.TITLE) state = State.TITLE;
                break;
            case KeyEvent.VK_1:
                if (state == State.TITLE) difficulty = Difficulty.EASY;
                break;
            case KeyEvent.VK_2:
                if (state == State.TITLE) difficulty = Difficulty.NORMAL;
                break;
            case KeyEvent.VK_3:
                if (state == State.TITLE) difficulty = Difficulty.HARD;
                break;
            case KeyEvent.VK_LEFT:
                if (state == State.TITLE) difficulty = shiftDifficulty(-1);
                break;
            case KeyEvent.VK_RIGHT:
                if (state == State.TITLE) difficulty = shiftDifficulty(1);
                break;
            default:
                break;
        }
    }

    private Difficulty shiftDifficulty(int delta) {
        Difficulty[] all = Difficulty.values();
        int i = Math.max(0, Math.min(all.length - 1, difficulty.ordinal() + delta));
        return all[i];
    }

    @Override
    public void keyReleased(KeyEvent e) {
        int code = e.getKeyCode();
        if (code == KeyEvent.VK_W || code == KeyEvent.VK_UP) up = false;
        if (code == KeyEvent.VK_S || code == KeyEvent.VK_DOWN) down = false;
    }

    @Override
    public void keyTyped(KeyEvent e) {
    }

    // ------------------------------------------------------------------- sound
    /** Tiny square-wave beeper (8-bit style). Fails silently if no audio device exists. */
    private static final class Sfx {
        static void beep(int hz, int ms) {
            Thread t = new Thread(() -> {
                try {
                    float rate = 22050f;
                    AudioFormat fmt = new AudioFormat(rate, 8, 1, true, false);
                    SourceDataLine line = AudioSystem.getSourceDataLine(fmt);
                    line.open(fmt, 4096);
                    line.start();
                    int n = (int) (rate * ms / 1000);
                    byte[] buf = new byte[n];
                    for (int i = 0; i < n; i++) {
                        boolean high = ((int) (i * hz * 2.0 / rate)) % 2 == 0;
                        int amp = (int) (40 * (1.0 - (double) i / n)); // quick decay
                        buf[i] = (byte) (high ? amp : -amp);
                    }
                    line.write(buf, 0, n);
                    line.drain();
                    line.close();
                } catch (Exception ignored) {
                    // no audio available: the game just stays silent
                }
            }, "sfx");
            t.setDaemon(true);
            t.start();
        }
    }
}