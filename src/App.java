import javax.swing.*;
import java.awt.*;
import java.awt.event.MouseEvent;
import java.awt.event.MouseMotionListener;
import java.util.ArrayList;
import java.util.List;
import java.util.function.ToDoubleFunction;

public class App extends JFrame {
    private static final int width = 1400;
    private static final int height = 1000;
    private static final int leftMargin = 80;
    private static final int rightMargin = 20;
    private static final int topMargin = 30;
    private static final int bottomMargin = 40;
    private static final int medianWindow = 14;

    private final List<Main.Day> days;
    private List<Double> items;
    private Scale scale;
    private String title;
    private ToDoubleFunction<Main.Day> extractor;
    private final ChartPanel panel;

    private App(List<Main.Day> days) {
        this.days = days;

        setSize(width, height);

        setLayout(new BorderLayout());

        panel = new ChartPanel();
        setupMetricSelector();
        add(panel, BorderLayout.CENTER);
        setupHoverInfo(panel, days);

        setMetric(Main.Data.EFFICIENCY);
    }

    public static void createVisualisation(List<Main.Day> days) {
        new App(days).setVisible(true);
    }

    private void setupMetricSelector() {
        JComboBox<Main.Data> selector = new JComboBox<>(Main.Data.values());
        selector.setSelectedItem(Main.Data.EFFICIENCY);
        selector.addActionListener(e -> setMetric((Main.Data) selector.getSelectedItem()));

        JPanel topBar = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 4));
        topBar.add(new JLabel("Metric:"));
        topBar.add(selector);
        add(topBar, BorderLayout.NORTH);
    }

    private void setMetric(Main.Data metric) {
        extractor = d -> d.getMetric(metric);
        title = metric.name();
        List<Double> newItems = days.stream().map(d -> extractor.applyAsDouble(d)).toList();
        items = newItems;
        scale = niceScale(newItems.stream().mapToDouble(Double::doubleValue).min().orElse(0),
                newItems.stream().mapToDouble(Double::doubleValue).max().orElse(1));
        panel.repaint();
    }

    private void setupHoverInfo(JPanel c, List<Main.Day> days) {
        c.setLayout(null);

        JLabel text = new JLabel("");
        RectangleComponent visualiserLine = new RectangleComponent(10, 1000, Color.BLACK);

        text.setOpaque(true);
        text.setBackground(Color.WHITE);
        text.setBorder(BorderFactory.createLineBorder(Color.BLACK));
        text.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 20));
        c.add(text);
        c.add(visualiserLine);

        c.addMouseMotionListener(new MouseMotionListener() {
            @Override
            public void mouseDragged(MouseEvent e) {
            }

            @Override
            public void mouseMoved(MouseEvent e) {
                double plotWidth = c.getWidth() - leftMargin - rightMargin;
                double itemWidth = plotWidth / items.size();

                int numIndex = (int) ((e.getX() - leftMargin) / itemWidth);
                if (numIndex < days.size() && numIndex >= 0) {
                    Main.Day d = days.get(numIndex);

                    double lineX = leftMargin + numIndex * itemWidth;
                    text.setText("<html>" + d + "</html>");
                    text.setBounds((int) (lineX + 10), c.getHeight() - 300, 420, 120);
                    visualiserLine.setBounds((int) (lineX + 5), 0, 1, 5000);
                } else {
                    text.setText("");
                }
            }
        });
    }

    private class ChartPanel extends JPanel {
        ChartPanel() {
            setLayout(new BorderLayout());
        }

        @Override
        protected void paintComponent(Graphics g) {
            super.paintComponent(g);
            Graphics2D g2 = (Graphics2D) g;

            int w = getWidth();
            int h = getHeight();

            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);

            g2.setColor(Color.WHITE);
            g2.fillRect(0, 0, w, h);

            double plotWidth = w - leftMargin - rightMargin;
            double plotHeight = h - topMargin - bottomMargin;
            double itemWidth = plotWidth / items.size();
            int bottomY = h - bottomMargin;

            // gridlines + Y axis labels
            g2.setColor(Color.LIGHT_GRAY);
            g2.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 12));
            for (double tick = scale.low; tick <= scale.high + 1e-9; tick += scale.step) {
                int y = (int) getYScale(scale, tick, plotHeight, bottomY);
                g2.drawLine(leftMargin, y, w - rightMargin, y);
                g2.setColor(Color.BLACK);
                g2.drawString(formatTick(tick), 8, y + 4);
                g2.setColor(Color.LIGHT_GRAY);
            }

            // axes
            g2.setColor(Color.BLACK);
            g2.drawLine(leftMargin, topMargin, leftMargin, bottomY);
            g2.drawLine(leftMargin, bottomY, w - rightMargin, bottomY);

            // raw line
            g2.setColor(new Color(0x4A, 0x90, 0xD9, 160));
            g2.setStroke(new BasicStroke(1f));
            drawSeries(g2, items, itemWidth, plotHeight, bottomY);

            // rolling median line
            g2.setColor(new Color(0xC0, 0x39, 0x2B));
            g2.setStroke(new BasicStroke(3f));
            drawSeries(g2, rollingMedian(items), itemWidth, plotHeight, bottomY);

            g2.setStroke(new BasicStroke(1f));

            // title
            g2.setColor(Color.BLACK);
            g2.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 16));
            FontMetrics fm = g2.getFontMetrics();
            g2.drawString(title, (w - fm.stringWidth(title)) / 2, 22);


        }
    }

    private void drawSeries(Graphics2D g2, List<Double> series, double itemWidth, double plotHeight, int bottomY) {
        if (series.isEmpty()) {
            return;
        }
        Polygon poly = new Polygon();
        for (int i = 0; i < series.size(); i++) {
            int x = leftMargin + (int) (i * itemWidth);
            int y = (int) getYScale(scale, series.get(i), plotHeight, bottomY);
            poly.addPoint(x, y);
        }
        g2.drawPolyline(poly.xpoints, poly.ypoints, poly.npoints);
    }

    private static List<Double> rollingMedian(List<Double> values) {
        List<Double> result = new ArrayList<>(values.size());
        for (int i = 0; i < values.size(); i++) {
            int start = Math.max(0, i - medianWindow / 2);
            int end = Math.min(values.size(), i + medianWindow / 2 + 1);
            double[] window = values.subList(start, end).stream().mapToDouble(Double::doubleValue).sorted().toArray();
            double median;
            if (window.length % 2 == 1) {
                median = window[window.length / 2];
            } else {
                median = (window[window.length / 2 - 1] + window[window.length / 2]) / 2.0;
            }
            result.add(median);
        }
        return result;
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
}
