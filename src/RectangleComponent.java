import javax.swing.*;
import java.awt.*;

public class RectangleComponent extends JComponent {
    private final Color color;

    public RectangleComponent(int width, int height, Color color) {
        this.color = color;
        setPreferredSize(new Dimension(width, height));
        setOpaque(false);
    }

    @Override
    protected void paintComponent(Graphics g) {
        super.paintComponent(g);

        Graphics2D g2 = (Graphics2D) g.create();
        try {
            g2.setColor(color);
            g2.fillRect(0, 0, getWidth(), getHeight());
        } finally {
            g2.dispose();
        }
    }
}