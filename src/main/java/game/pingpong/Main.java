package game.pingpong;
import javax.swing.*;
import java.awt.*;


public class Main {
    public static void main(String[] args) {
        JFrame window = new JFrame("Ping Pong 2D");
        SimpleGame gamePanel = new SimpleGame();

        window.setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        window.setResizable(false);
        window.add(gamePanel);
        window.pack();
        window.setLocationRelativeTo(null); // Center on screen
        window.setVisible(true);

        new Thread(gamePanel).start(); // Start the game loop
    }
}