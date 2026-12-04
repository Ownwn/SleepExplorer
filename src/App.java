import javax.swing.*;
import java.awt.*;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Path2D;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

public class App extends JFrame {
    private static final int width = 1400;
    private static final int height = 1000;
    private static final int leftMargin = 90;
    private static final int rightMargin = 30;
    private static final int topMargin = 50;
    private static final int bottomMargin = 60;
    private static final int defaultMedianWindow = 14;
    private static final int minMedianWindow = 3;
    private static final int maxMedianWindow = 60;
    /** a median point needs at least this many real values in its window, otherwise it's left as a gap */
    private static final int minMedianSamples = 4;
    /** break the line rather than join across more than this many nights without a recording */
    private static final int maxJoinGapDays = 3;

    private static final Color rawColor = new Color(0x4A, 0x90, 0xD9, 150);
    private static final Color medianColor = new Color(0xC0, 0x39, 0x2B);
    private static final Color gridColor = new Color(0xE6, 0xE6, 0xE6);
    private static final Color axisColor = new Color(0x55, 0x55, 0x55);
    private static final Color textColor = new Color(0x33, 0x33, 0x33);
    private static final Color mutedText = new Color(0x77, 0x77, 0x77);

    private static final Font tickFont = new Font(Font.SANS_SERIF, Font.PLAIN, 12);
    private static final Font labelFont = new Font(Font.SANS_SERIF, Font.PLAIN, 13);
    private static final Font titleFont = new Font(Font.SANS_SERIF, Font.BOLD, 18);
    private static final Font tooltipFont = new Font(Font.SANS_SERIF, Font.PLAIN, 14);
    private static final Font tooltipBold = tooltipFont.deriveFont(Font.BOLD);

    private static final DateTimeFormatter monthFmt = DateTimeFormatter.ofPattern("MMM yyyy");
    private static final DateTimeFormatter dayFmt = DateTimeFormatter.ofPattern("EEE d MMM yyyy");
    private static final DateTimeFormatter clockFmt = DateTimeFormatter.ofPattern("HH:mm");

    private final List<Main.Day> days;
    /** x position of each night, in days since the first night */
    private final double[] xDays;
    private final LocalDate firstDate;
    private final ChartPanel panel;

    private Main.Data metric;
    private int medianWindow = defaultMedianWindow;
    private double[] values;
    private double[] medians;
    private Scale scale;
    private int validCount;
    private int hoverIndex = -1;

    private App(List<Main.Day> days) {
        this.days = days;
        this.xDays = new double[days.size()];
        LocalDate first = null;
        for (int i = 0; i < days.size(); i++) {
            LocalDate d = days.get(i).date();
            if (first == null && d != null) first = d;
            if (d != null && first != null) {
                xDays[i] = d.toEpochDay() - first.toEpochDay();
            } else {
                xDays[i] = i == 0 ? 0 : xDays[i - 1] + 1;
            }
        }
        this.firstDate = first;

        setTitle("Sleep Explorer");
        setSize(width, height);
        setDefaultCloseOperation(EXIT_ON_CLOSE);
        setLayout(new BorderLayout());

        panel = new ChartPanel();
        setupMetricSelector();
        add(panel, BorderLayout.CENTER);
        setupHover();

        setMetric(Main.Data.EFFICIENCY);
    }

    public static void createVisualisation(List<Main.Day> days) {
        SwingUtilities.invokeLater(() -> new App(days).setVisible(true));
    }

    private void setupMetricSelector() {
        Main.Data[] plottable = Arrays.stream(Main.Data.values()).filter(Main.Data::isPlottable).toArray(Main.Data[]::new);
        JComboBox<Main.Data> selector = new JComboBox<>(plottable);
        selector.setSelectedItem(Main.Data.EFFICIENCY);
        selector.addActionListener(e -> setMetric((Main.Data) selector.getSelectedItem()));

        JPanel topBar = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 4));
        topBar.add(new JLabel("Metric:"));
        topBar.add(selector);

        topBar.add(Box.createHorizontalStrut(24));
        topBar.add(new JLabel("Median window:"));
        JSlider slider = new JSlider(minMedianWindow, maxMedianWindow, defaultMedianWindow);
        slider.setPreferredSize(new Dimension(260, slider.getPreferredSize().height));
        JLabel windowLabel = new JLabel(defaultMedianWindow + " nights");
        // fixed width so the layout doesn't shift as the number changes
        windowLabel.setPreferredSize(new Dimension(80, windowLabel.getPreferredSize().height));
        slider.addChangeListener(e -> {
            windowLabel.setText(slider.getValue() + " nights");
            setMedianWindow(slider.getValue());
        });
        topBar.add(slider);
        topBar.add(windowLabel);

        add(topBar, BorderLayout.NORTH);
    }

    private void setMetric(Main.Data metric) {
        this.metric = metric;
        values = days.stream().mapToDouble(d -> d.getMetric(metric)).toArray();
        medians = rollingMedian(values, medianWindow);

        double min = Double.POSITIVE_INFINITY, max = Double.NEGATIVE_INFINITY;
        validCount = 0;
        for (double v : values) {
            if (Double.isNaN(v)) continue;
            min = Math.min(min, v);
            max = Math.max(max, v);
            validCount++;
        }
        if (validCount == 0) {
            min = 0;
            max = 1;
        }
        if (metric == Main.Data.EFFICIENCY) max = Math.min(max, 100);
        scale = niceScale(min, max, metric.unit == Main.Unit.DURATION);
        panel.invalidateCache();
        panel.repaint();
    }

    private void setMedianWindow(int window) {
        if (window == medianWindow) return;
        medianWindow = window;
        medians = rollingMedian(values, window);
        panel.invalidateCache();
        panel.repaint();
    }

    private void setupHover() {
        MouseAdapter adapter = new MouseAdapter() {
            @Override
            public void mouseMoved(MouseEvent e) {
                int idx = indexAt(e.getX());
                if (idx != hoverIndex) {
                    hoverIndex = idx;
                    panel.repaint();
                }
            }

            @Override
            public void mouseDragged(MouseEvent e) {
                mouseMoved(e);
            }

            @Override
            public void mouseExited(MouseEvent e) {
                hoverIndex = -1;
                panel.repaint();
            }
        };
        panel.addMouseMotionListener(adapter);
        panel.addMouseListener(adapter);
    }

    private int indexAt(int mouseX) {
        if (days.isEmpty()) return -1;
        double plotWidth = panel.getWidth() - leftMargin - rightMargin;
        if (mouseX < leftMargin - 10 || mouseX > leftMargin + plotWidth + 10) return -1;
        int best = 0;
        for (int i = 1; i < days.size(); i++) {
            if (Math.abs(xFor(i, plotWidth) - mouseX) < Math.abs(xFor(best, plotWidth) - mouseX)) best = i;
        }
        return best;
    }

    private double span() {
        return xDays.length == 0 ? 1 : Math.max(1, xDays[xDays.length - 1]);
    }

    private double xFor(int i, double plotWidth) {
        return leftMargin + xDays[i] / span() * plotWidth;
    }

    /**
     * The chart itself only changes when the metric or size does, so it's rendered once into an
     * image and reused; each hover repaint just blits that and draws the hover layer on top.
     */
    private class ChartPanel extends JPanel {
        private BufferedImage cache;

        void invalidateCache() {
            cache = null;
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            try {
                int w = getWidth(), h = getHeight();
                // render at the screen's pixel density so it stays sharp on HiDPI displays
                double sx = g2.getTransform().getScaleX(), sy = g2.getTransform().getScaleY();
                int pw = (int) Math.ceil(w * sx), ph = (int) Math.ceil(h * sy);
                if (pw <= 0 || ph <= 0) return;

                if (cache == null || cache.getWidth() != pw || cache.getHeight() != ph) {
                    cache = new BufferedImage(pw, ph, BufferedImage.TYPE_INT_RGB);
                    Graphics2D cg = cache.createGraphics();
                    try {
                        cg.scale(sx, sy);
                        paintChart(cg, w, h);
                    } finally {
                        cg.dispose();
                    }
                }
                g2.drawImage(cache, 0, 0, w, h, null);

                double plotWidth = w - leftMargin - rightMargin;
                double plotHeight = h - topMargin - bottomMargin;
                if (validCount > 0 && hoverIndex >= 0 && hoverIndex < days.size() && plotWidth >= 50 && plotHeight >= 50) {
                    setHints(g2);
                    drawHover(g2, w, h, plotWidth, plotHeight, h - bottomMargin);
                }
            } finally {
                g2.dispose();
            }
        }
    }

    private static void setHints(Graphics2D g2) {
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g2.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
    }

    /** Everything except the hover layer. */
    private void paintChart(Graphics2D g2, int w, int h) {
        setHints(g2);

        g2.setColor(Color.WHITE);
        g2.fillRect(0, 0, w, h);

        double plotWidth = w - leftMargin - rightMargin;
        double plotHeight = h - topMargin - bottomMargin;
        if (plotWidth < 50 || plotHeight < 50) return;
        int bottomY = h - bottomMargin;
        int rightX = w - rightMargin;

        // title
        g2.setColor(textColor);
        g2.setFont(titleFont);
        FontMetrics tfm = g2.getFontMetrics();
        g2.drawString(metric.label, (w - tfm.stringWidth(metric.label)) / 2, 30);

        // horizontal gridlines + Y tick labels
        g2.setFont(tickFont);
        FontMetrics fm = g2.getFontMetrics();
        int widestTick = 0;
        for (double tick = scale.low; tick <= scale.high + scale.step * 1e-6; tick += scale.step) {
            int y = (int) Math.round(yFor(tick, plotHeight, bottomY));
            g2.setColor(gridColor);
            g2.drawLine(leftMargin, y, rightX, y);
            String label = formatTick(tick);
            widestTick = Math.max(widestTick, fm.stringWidth(label));
            g2.setColor(mutedText);
            g2.drawString(label, leftMargin - 8 - fm.stringWidth(label), y + fm.getAscent() / 2 - 1);
        }

        // X ticks: one per month, skipping labels that would collide
        drawMonthTicks(g2, plotWidth, bottomY);

        // axes
        g2.setColor(axisColor);
        g2.drawLine(leftMargin, topMargin, leftMargin, bottomY);
        g2.drawLine(leftMargin, bottomY, rightX, bottomY);

        // axis titles
        g2.setFont(labelFont);
        g2.setColor(textColor);
        FontMetrics lfm = g2.getFontMetrics();
        String xTitle = "Night";
        g2.drawString(xTitle, leftMargin + (int) (plotWidth - lfm.stringWidth(xTitle)) / 2, h - 12);

        String yTitle = yAxisTitle();
        Graphics2D rot = (Graphics2D) g2.create();
        int yTitleX = Math.max(lfm.getAscent(), leftMargin - 8 - widestTick - 10);
        rot.translate(yTitleX, topMargin + plotHeight / 2 + lfm.stringWidth(yTitle) / 2.0);
        rot.rotate(-Math.PI / 2);
        rot.drawString(yTitle, 0, 0);
        rot.dispose();

        if (validCount == 0) {
            String msg = "No data recorded for this metric";
            g2.setColor(mutedText);
            g2.drawString(msg, leftMargin + (int) (plotWidth - lfm.stringWidth(msg)) / 2, topMargin + (int) plotHeight / 2);
            return;
        }

        // data
        Shape oldClip = g2.getClip();
        g2.clipRect(leftMargin, topMargin - 4, (int) plotWidth + 1, (int) plotHeight + 8);

        g2.setColor(rawColor);
        g2.setStroke(new BasicStroke(1.2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        drawSeries(g2, values, plotWidth, plotHeight, bottomY);

        g2.setColor(medianColor);
        g2.setStroke(new BasicStroke(2.5f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        drawSeries(g2, medians, plotWidth, plotHeight, bottomY);

        g2.setClip(oldClip);
        g2.setStroke(new BasicStroke(1f));

        drawLegend(g2, rightX, topMargin);
    }

    private void drawMonthTicks(Graphics2D g2, double plotWidth, int bottomY) {
        if (firstDate == null) return;
        g2.setFont(tickFont);
        FontMetrics fm = g2.getFontMetrics();

        // pick the smallest month interval whose labels don't overlap
        double pxPerMonth = plotWidth / span() * 30.44;
        int labelW = fm.stringWidth("Mmm 0000") + 16;
        int interval = 12;
        for (int candidate : new int[]{1, 2, 3, 6, 12}) {
            if (candidate * pxPerMonth >= labelW) {
                interval = candidate;
                break;
            }
        }

        LocalDate last = firstDate.plusDays((long) span());
        for (LocalDate m = firstDate.withDayOfMonth(1); !m.isAfter(last); m = m.plusMonths(1)) {
            if ((m.getMonthValue() - 1) % interval != 0) continue;
            double offset = m.toEpochDay() - firstDate.toEpochDay();
            if (offset < 0) continue;
            int x = (int) Math.round(leftMargin + offset / span() * plotWidth);
            String label = m.format(monthFmt);
            int lw = fm.stringWidth(label);

            g2.setColor(gridColor);
            g2.drawLine(x, topMargin, x, bottomY);
            g2.setColor(axisColor);
            g2.drawLine(x, bottomY, x, bottomY + 5);
            g2.setColor(mutedText);
            g2.drawString(label, x - lw / 2, bottomY + 8 + fm.getAscent());
        }
    }

    private void drawLegend(Graphics2D g2, int rightX, int top) {
        g2.setFont(tickFont);
        FontMetrics fm = g2.getFontMetrics();
        String[] labels = {"Nightly", medianWindow + "-night median"};
        Color[] colors = {rawColor, medianColor};
        float[] strokes = {1.5f, 2.5f};

        int x = rightX;
        for (int i = labels.length - 1; i >= 0; i--) {
            int tw = fm.stringWidth(labels[i]);
            x -= tw;
            g2.setColor(textColor);
            g2.drawString(labels[i], x, top - 10);
            x -= 26;
            g2.setColor(colors[i]);
            g2.setStroke(new BasicStroke(strokes[i], BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            int ly = top - 10 - fm.getAscent() / 2 + 1;
            g2.drawLine(x, ly, x + 20, ly);
            x -= 18;
        }
        g2.setStroke(new BasicStroke(1f));
    }

    private void drawHover(Graphics2D g2, int w, int h, double plotWidth, double plotHeight, int bottomY) {
        int i = hoverIndex;
        Main.Day day = days.get(i);
        double x = xFor(i, plotWidth);

        g2.setColor(new Color(0, 0, 0, 90));
        g2.setStroke(new BasicStroke(1f, BasicStroke.CAP_BUTT, BasicStroke.JOIN_MITER, 10f, new float[]{4f, 4f}, 0f));
        g2.draw(new java.awt.geom.Line2D.Double(x, topMargin, x, bottomY));
        g2.setStroke(new BasicStroke(1.5f));

        drawDot(g2, x, values[i], rawColor.darker(), plotHeight, bottomY);
        drawDot(g2, x, medians[i], medianColor, plotHeight, bottomY);

        // tooltip content
        List<String[]> rows = new ArrayList<>();
        rows.add(new String[]{metric.label, formatValue(values[i])});
        rows.add(new String[]{medianWindow + "-night median", formatValue(medians[i])});
        LocalDateTime bed = day.dateTime(Main.Data.BEDTIME);
        LocalDateTime wake = day.dateTime(Main.Data.WAKETIME);
        if (bed != null && wake != null) {
            rows.add(new String[]{"Bed → wake", bed.format(clockFmt) + " → " + wake.format(clockFmt)});
        }
        LocalDate date = day.date();
        String heading = date != null ? date.format(dayFmt) : String.valueOf(day.isoTimes().get(Main.Data.FROMDATE));

        g2.setFont(tooltipFont);
        FontMetrics fm = g2.getFontMetrics();
        FontMetrics bfm = g2.getFontMetrics(tooltipBold);
        int pad = 10, gap = 18, lineH = fm.getHeight() + 2;
        int labelCol = 0, valueCol = 0;
        for (String[] r : rows) {
            labelCol = Math.max(labelCol, fm.stringWidth(r[0]));
            valueCol = Math.max(valueCol, bfm.stringWidth(r[1]));
        }
        int boxW = Math.max(bfm.stringWidth(heading), labelCol + gap + valueCol) + pad * 2;
        int boxH = pad * 2 + lineH * (rows.size() + 1) + 4;

        // place right of the cursor line, flip to the left if it would go off-screen
        int boxX = (int) x + 14;
        if (boxX + boxW > w - 4) boxX = (int) x - 14 - boxW;
        boxX = Math.max(4, boxX);
        int boxY = Math.clamp(topMargin + 10, 4, Math.max(4, h - boxH - 4));

        g2.setColor(new Color(0, 0, 0, 30));
        g2.fill(new RoundRectangle2D.Double(boxX + 2, boxY + 3, boxW, boxH, 10, 10));
        g2.setColor(new Color(255, 255, 255, 245));
        g2.fill(new RoundRectangle2D.Double(boxX, boxY, boxW, boxH, 10, 10));
        g2.setColor(new Color(0xCC, 0xCC, 0xCC));
        g2.setStroke(new BasicStroke(1f));
        g2.draw(new RoundRectangle2D.Double(boxX, boxY, boxW, boxH, 10, 10));

        int ty = boxY + pad + fm.getAscent();
        g2.setColor(textColor);
        g2.setFont(tooltipBold);
        g2.drawString(heading, boxX + pad, ty);
        ty += lineH + 4;
        for (String[] r : rows) {
            g2.setFont(tooltipFont);
            g2.setColor(mutedText);
            g2.drawString(r[0], boxX + pad, ty);
            g2.setFont(tooltipBold);
            g2.setColor(textColor);
            g2.drawString(r[1], boxX + boxW - pad - bfm.stringWidth(r[1]), ty);
            ty += lineH;
        }
    }

    private void drawDot(Graphics2D g2, double x, double value, Color color, double plotHeight, int bottomY) {
        if (Double.isNaN(value)) return;
        double y = yFor(value, plotHeight, bottomY);
        double r = 4.5;
        Ellipse2D dot = new Ellipse2D.Double(x - r, y - r, r * 2, r * 2);
        g2.setColor(Color.WHITE);
        g2.fill(dot);
        g2.setColor(color);
        g2.draw(dot);
    }

    /** Draws a line through the series, leaving gaps where values are missing (NaN). */
    private void drawSeries(Graphics2D g2, double[] series, double plotWidth, double plotHeight, int bottomY) {
        Path2D.Double path = new Path2D.Double();
        int prev = -1;
        for (int i = 0; i < series.length; i++) {
            if (Double.isNaN(series[i])) {
                prev = -1;
                continue;
            }
            double x = xFor(i, plotWidth);
            double y = yFor(series[i], plotHeight, bottomY);
            if (prev >= 0 && xDays[i] - xDays[prev] <= maxJoinGapDays) {
                path.lineTo(x, y);
            } else {
                path.moveTo(x, y);
                // tiny stub so an isolated point is still visible
                path.lineTo(x + 0.01, y);
            }
            prev = i;
        }
        g2.draw(path);
    }

    /** Centered rolling median that ignores missing values. */
    private static double[] rollingMedian(double[] values, int medianWindow) {
        double[] result = new double[values.length];
        for (int i = 0; i < values.length; i++) {
            // exactly medianWindow nights, centred on i (one extra night after i when the window is even)
            int start = Math.max(0, i - (medianWindow - 1) / 2);
            int end = Math.min(values.length, i + medianWindow / 2 + 1);
            double[] window = Arrays.stream(values, start, end).filter(v -> !Double.isNaN(v)).sorted().toArray();
            if (window.length < Math.min(minMedianSamples, end - start)) {
                result[i] = Double.NaN;
            } else if (window.length % 2 == 1) {
                result[i] = window[window.length / 2];
            } else {
                result[i] = (window[window.length / 2 - 1] + window[window.length / 2]) / 2.0;
            }
        }
        return result;
    }

    private double yFor(double value, double plotHeight, int bottomY) {
        double fraction = (value - scale.low) / (scale.high - scale.low);
        return bottomY - fraction * plotHeight;
    }

    private String yAxisTitle() {
        return switch (metric.unit) {
            case DURATION -> metric.label + " (h:mm)";
            case PERCENT -> metric.label + " (%)";
            case BPM -> metric.label + " (bpm)";
            case MS -> metric.label + " (ms)";
            case BREATHS -> metric.label + " (breaths/min)";
            case DATE -> metric.label;
        };
    }

    private String formatTick(double tick) {
        if (metric.unit == Main.Unit.DURATION) {
            long totalMin = Math.round(tick * 60);
            return String.format("%d:%02d", totalMin / 60, totalMin % 60);
        }
        if (Math.abs(tick - Math.rint(tick)) < 1e-9) {
            return String.valueOf(Math.round(tick));
        }
        return String.valueOf(Math.round(tick * 10.0) / 10.0);
    }

    private String formatValue(double v) {
        if (Double.isNaN(v)) return "—";
        if (metric.unit == Main.Unit.DURATION) {
            long totalMin = Math.round(v * 60);
            long hrs = totalMin / 60, mins = totalMin % 60;
            return hrs == 0 ? mins + "m" : hrs + "h " + mins + "m";
        }
        String num = Math.abs(v - Math.rint(v)) < 1e-9 ? String.valueOf(Math.round(v)) : String.format("%.1f", v);
        return num + metric.unit.suffix;
    }

    /**
     * Picks round axis bounds and a step giving roughly 5-10 gridlines.
     * Durations (in hours) step in clock-friendly amounts (5m, 15m, 30m, 1h...) rather than decimals.
     */
    private static Scale niceScale(double min, double max, boolean duration) {
        if (max - min < 1e-9) {
            double pad = min == 0 ? 1 : Math.abs(min) * 0.1;
            min -= pad;
            max += pad;
        }

        double rawStep = (max - min) / 25.0;
        double step;
        if (duration) {
            double[] minuteSteps = {1, 2, 5, 10, 15, 20, 30, 60, 120, 180, 240, 360, 720};
            step = minuteSteps[minuteSteps.length - 1] / 60.0;
            for (double m : minuteSteps) {
                if (m / 60.0 >= rawStep) {
                    step = m / 60.0;
                    break;
                }
            }
        } else {
            double magnitude = Math.pow(10, Math.floor(Math.log10(rawStep)));
            double err = rawStep / magnitude;
            if (err > 5) step = 10 * magnitude;
            else if (err > 2) step = 5 * magnitude;
            else if (err > 1) step = 2 * magnitude;
            else step = magnitude;
        }

        double low = Math.floor(min / step) * step;
        double high = Math.ceil(max / step) * step;
        return new Scale(low, high, step);
    }

    private record Scale(double low, double high, double step) {}
}
