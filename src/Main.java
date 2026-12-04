import java.nio.file.Path;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeParseException;
import java.util.*;

public class Main {
    public static final Path csvPath = Path.of("");
    public static final String separator = ",";

    public static void main(String[] args) {
        CsvParser parser = new CsvParser(csvPath, separator);
        parser.searchForCsv();

        List<Day> days = parseDays(parser.readCsvRows());

        App.createVisualisation(days);
    }

    private static String lookup(Map<String, String> row, Data data) {
        for (String key : data.keys) {
            String value = row.get(key);
            if (value != null) {
                return value;
            }
        }
        return null;
    }

    public static List<Day> parseDays(List<Map<String, String>> rows) {

        assert rows.stream().map(Map::size).distinct().count() == 1L;

        List<Day> days = new ArrayList<>();
        for (var row : rows) {
            Map<Data, String> data = new HashMap<>();
            for (Data val : Data.values()) {
                data.put(val, lookup(row, val));
            }

            Map<Data, String> isos = new HashMap<>();
            isos.put(Data.FROMDATE, data.remove(Data.FROMDATE));
            isos.put(Data.TODATE, data.remove(Data.TODATE));
            isos.put(Data.BEDTIME, data.remove(Data.BEDTIME));
            isos.put(Data.WAKETIME, data.remove(Data.WAKETIME));

            days.add(new Day(isos, data));
        }

        return days;
    }

    enum Unit {
        DATE(""), DURATION(""), PERCENT("%"), BPM(" bpm"), MS(" ms"), BREATHS(" /min");

        final String suffix;

        Unit(String suffix) {
            this.suffix = suffix;
        }
    }

    enum Data {
        FROMDATE("From date", Unit.DATE, true, "fromDate", "deFecha"),
        TODATE("To date", Unit.DATE, true, "toDate", "aFecha"),
        BEDTIME("Bedtime", Unit.DATE, true, "bedtime", "horaDedormir"),
        WAKETIME("Wake time", Unit.DATE, true, "waketime", "horaDedespertarse"),
        INBEDTIME("Time in bed", Unit.DURATION, false, "inBed", "enCama"),
        AWAKETIME("Time awake", Unit.DURATION, true, "awake", "despierto"),
        FELLASLEEPTIME("Time to fall asleep", Unit.DURATION, true, "fellAsleepIn", "seDurmióEn"),
        ASLEEPTIME("Time asleep", Unit.DURATION, false, "asleep", "dormido"),
        EFFICIENCY("Sleep efficiency", Unit.PERCENT, false, "efficiency", "eficiencia"),
        REMTIME("REM sleep", Unit.DURATION, false, "REM", "???????"),
        DEEPTIME("Deep sleep", Unit.DURATION, false, "deep", "sueñoProfundo"),
        SLEEPBPM("Sleeping heart rate", Unit.BPM, false, "sleepBPM", "LPMdormido"),
        DAYBPM("Daytime heart rate", Unit.BPM, false, "dayBPM", "LPMdía"),
        WAKINGBPM("Waking heart rate", Unit.BPM, false, "wakingBPM", "LPMdespierto"),
        AWAKEHRV("HRV (awake)", Unit.MS, false, "hrv", "VFC"),
        SLEEPHRV("HRV (asleep)", Unit.MS, false, "sleepHRV", "VFCdormido"),
        SPO2("Blood oxygen (SpO2)", Unit.PERCENT, false, "SpO2Avg", "mediaSatOx"),
        RESPRATE("Respiratory rate", Unit.BREATHS, false, "respAvg", "mediaResp");

        final String label;
        final Unit unit;
        /** false if a value of exactly 0 means "not recorded" rather than a real measurement */
        final boolean zeroIsValid;
        final String keys[];

        Data(String label, Unit unit, boolean zeroIsValid, String... keys) {
            this.label = label;
            this.unit = unit;
            this.zeroIsValid = zeroIsValid;
            this.keys = Arrays.copyOf(keys, keys.length);
        }

        boolean isPlottable() {
            return unit != Unit.DATE;
        }

        @Override
        public String toString() {
            return label;
        }
    }

    record Day(Map<Data, String> isoTimes, Map<Data, String> numericalValues) {
        @Override
        public String toString() {
            return "Evening of " + isoTimes.get(Data.FROMDATE) + ", efficiency: " + numericalValues.get(Data.EFFICIENCY);
        }

        public double getEfficiency() {
            double d = Double.parseDouble(numericalValues.get(Data.EFFICIENCY));
            return Math.clamp(d, 0, 100);
        }

        /** @return the value, or NaN if it is missing or unparseable */
        public double getMetric(Data metric) {
            String v = numericalValues.get(metric);
            if (v == null || v.isBlank()) return Double.NaN;
            double d;
            try {
                d = Double.parseDouble(v);
            } catch (NumberFormatException e) {
                String[] parts = v.split(":");
                if (parts.length != 3) return Double.NaN;
                try {
                    d = Integer.parseInt(parts[0]) + Integer.parseInt(parts[1]) / 60.0
                            + Integer.parseInt(parts[2]) / 3600.0;
                } catch (NumberFormatException e2) {
                    return Double.NaN;
                }
            }
            if (d == 0 && !metric.zeroIsValid) return Double.NaN;
            if (metric == Data.EFFICIENCY) return Math.clamp(d, 0, 100);
            return d;
        }

        /** The evening this night started on, based on bedtime (shifted back so post-midnight bedtimes count as the previous evening). */
        public LocalDate date() {
            LocalDateTime bed = dateTime(Data.BEDTIME);
            return bed == null ? null : bed.minusHours(6).toLocalDate();
        }

        public LocalDateTime dateTime(Data which) {
            String v = isoTimes.get(which);
            if (v == null) return null;
            try {
                return LocalDateTime.parse(v.trim().replace(' ', 'T'));
            } catch (DateTimeParseException e) {
                return null;
            }
        }
    }
}