import javax.swing.*;
import java.awt.*;
import java.util.List;
import java.util.function.ToDoubleFunction;

public class App extends JFrame {
    private static final int width = 1400;
    private static final int height = 1000;
    private static final int leftMargin = 80;
    private static final int rightMargin = 20;
    private static final int topMargin = 30;
    private static final int bottomMargin = 40;

    private App(ConsumerWithGraphics draw) {
        setSize(width, height);

        JPanel panel = new JPanel() {
            @Override
            protected void paintComponent(Graphics g) {
                super.paintComponent(g);
                draw.accept((Graphics2D) g);
            }
        };
        add(panel);
    }

    public static void createVisualisation(List<Main.Day> days) {
        createVisualisation(days, Main.Day::getEfficiency, "Efficiency (%)");
    }

    public static void createVisualisation(List<Main.Day> days, ToDoubleFunction<Main.Day> extractor, String title) {
        List<Double> items = days.stream().map(d -> extractor.applyAsDouble(d)).toList();

        Scale scale = niceScale(items.stream().mapToDouble(Double::doubleValue).min().orElse(0),
                items.stream().mapToDouble(Double::doubleValue).max().orElse(1));

        ConsumerWithGraphics toDraw = drawer(scale, items, title);
        new App(toDraw).setVisible(true);
    }

    private static ConsumerWithGraphics drawer(Scale scale, List<Double> items, String title) {
        double plotWidth = width - leftMargin - rightMargin;
        double plotHeight = height - topMargin - bottomMargin;
        double itemWidth = plotWidth / items.size();

        return g -> {
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);

            g.setColor(Color.WHITE);
            g.fillRect(0, 0, width, height);

            int bottomY = height - bottomMargin;

            // gridlines + Y axis labels
            g.setColor(Color.LIGHT_GRAY);
            g.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 12));
            for (double tick = scale.low; tick <= scale.high + 1e-9; tick += scale.step) {
                int y = (int) getYScale(scale, tick, plotHeight, bottomY);
                g.drawLine(leftMargin, y, width - rightMargin, y);
                g.setColor(Color.BLACK);
                g.drawString(formatTick(tick), 8, y + 4);
                g.setColor(Color.LIGHT_GRAY);
            }

            // axes
            g.setColor(Color.BLACK);
            g.drawLine(leftMargin, topMargin, leftMargin, bottomY);
            g.drawLine(leftMargin, bottomY, width - rightMargin, bottomY);

            // bars
            for (int i = 0; i < items.size(); i++) {
                double value = items.get(i);
                int x = leftMargin + (int) (i * itemWidth);
                int barTop = (int) getYScale(scale, value, plotHeight, bottomY);
                int barWidth = Math.max(1, (int) itemWidth - 2);
                g.setColor(new Color(0x4A, 0x90, 0xD9));
                g.fillRect(x + 1, barTop, barWidth, bottomY - barTop);
                g.setColor(Color.DARK_GRAY);
                g.drawRect(x + 1, barTop, barWidth, bottomY - barTop);
            }

            // title
            g.setColor(Color.BLACK);
            g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 16));
            FontMetrics fm = g.getFontMetrics();
            g.drawString(title, (width - fm.stringWidth(title)) / 2, 22);
        };
    }

    private static double getYScale(Scale scale, double value, double plotHeight, int bottomY) {
        double fraction = (value - scale.low) / (scale.high - scale.low);
        return bottomY - fraction * plotHeight;
    }

    private static String formatTick(double tick) {
        if (tick == Math.floor(tick) && !Double.isInfinite(tick)) {
            return String.valueOf((long) tick);
        }
        return String.valueOf(Math.round(tick * 10.0) / 10.0);
    }

    private static Scale niceScale(double min, double max) {
        if (min == max) {
            if (min == 0) {
                max = 1;
            } else {
                double pad = Math.abs(min) * 0.1;
                min -= pad;
                max += pad;
            }
        }

        double range = max - min;
        double rawStep = range / 10.0;
        double magnitude = Math.pow(10, Math.floor(Math.log10(rawStep)));
        double magnitudeError = rawStep / magnitude;

        double step;
        if (magnitudeError >= 7.5) step = 10 * magnitude;
        else if (magnitudeError >= 3.5) step = 5 * magnitude;
        else if (magnitudeError >= 1.5) step = 2 * magnitude;
        else step = magnitude;

        double low = Math.floor(min / step) * step;
        double high = Math.ceil(max / step) * step;
        return new Scale(low, high, step);
    }

    private record Scale(double low, double high, double step) {}

    @FunctionalInterface
    private interface ConsumerWithGraphics {
        void accept(Graphics2D g);
    }
}
