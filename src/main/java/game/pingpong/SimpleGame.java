package game.pingpong;

import javax.swing.*;
import java.awt.*;
import java.awt.event.KeyEvent;
import java.awt.event.KeyListener;

public class SimpleGame extends JPanel implements Runnable, KeyListener {
    // Player coordinates
    private int playerX = 0;
    private int playerY = 150;
    private final int speed = 5;
    private boolean up, down, left, right;

    public SimpleGame() {
        setPreferredSize(new Dimension(700, 500));
        setBackground(Color.BLACK);
        setFocusable(true);
        addKeyListener(this);
    }


    // The Game Loop (runs ~60 FPS)
    @Override
    public void run() {
        while (true) {
            update();
            repaint(); // Calls paintComponent
            try {
                Thread.sleep(16); // ~60 frames per second
            } catch (InterruptedException e) {
                e.printStackTrace();
            }
        }
    }

    // Update game logic and movement
    private void update() {
        if (up) playerY -= speed;
        if (down) playerY += speed;
        if (left) playerX -= speed;
        if (right) playerX += speed;
    }

    // Render graphics to the screen
    @Override
    protected void paintComponent(Graphics g) {
        super.paintComponent(g);

        // Converte para Graphics2D para ter linhas mais bonitas e grossas
        Graphics2D g2 = (Graphics2D) g;
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);

        int largura = getWidth();
        int altura = getHeight();

        // 1. DESENHAR O GRAMADO (Fundo)
        g2.setColor(new Color(34, 139, 34)); // Verde gramado
        g2.fillRect(0, 100, largura, altura);

        // 2. DESENHAR AS LINHAS DO CAMPO
        g2.setColor(Color.WHITE);
        g2.setStroke(new BasicStroke(3)); // Espessura da linha (3 pixels)

        // Linhas externas (margem de 20px)
        g2.drawRect(0, 100, largura -1, altura -100);

        // Linha do meio-campo
        g2.drawLine(largura / 2, 100, largura / 2, altura );

        // Grande área esquerda e direita
        int raioLateral = 100;
        g2.drawOval(- raioLateral, 200, raioLateral * 2, raioLateral * 2);
        g2.drawOval(largura - raioLateral, 200, raioLateral * 2, raioLateral * 2);

        // 3. DESENHAR O JOGADOR (Fica por cima do campo)
        g2.setColor(Color.YELLOW); // Mudei para amarelo para destacar no verde
        g2.fillRect(playerX, playerY, 30, 80);
    }

    // Handle keyboard input
    @Override
    public void keyPressed(KeyEvent e) {
        int code = e.getKeyCode();
        if (code == KeyEvent.VK_W || code == KeyEvent.VK_UP) up = true;
        if (code == KeyEvent.VK_S || code == KeyEvent.VK_DOWN) down = true;
        if (code == KeyEvent.VK_A || code == KeyEvent.VK_LEFT) left = true;
        if (code == KeyEvent.VK_D || code == KeyEvent.VK_RIGHT) right = true;
    }

    @Override
    public void keyReleased(KeyEvent e) {
        int code = e.getKeyCode();
        if (code == KeyEvent.VK_W || code == KeyEvent.VK_UP) up = false;
        if (code == KeyEvent.VK_S || code == KeyEvent.VK_DOWN) down = false;
        if (code == KeyEvent.VK_A || code == KeyEvent.VK_LEFT) left = false;
        if (code == KeyEvent.VK_D || code == KeyEvent.VK_RIGHT) right = false;
    }

    @Override
    public void keyTyped(KeyEvent e) {}
}
