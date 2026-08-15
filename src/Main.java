import java.nio.file.Path;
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

    enum Data {
        FROMDATE("fromDate", "deFecha"),
        TODATE("toDate", "aFecha"),
        BEDTIME("bedtime", "horaDedormir"),
        WAKETIME("waketime", "horaDedespertarse"),
        INBEDTIME("inBed", "enCama"),
        AWAKETIME("awake", "despierto"),
        FELLASLEEPTIME("fellAsleepIn", "seDurmióEn"),
        ASLEEPTIME("asleep", "dormido"),
        EFFICIENCY("efficiency", "eficiencia"),
        REMTIME("REM", "???????"),
        DEEPTIME("deep", "sueñoProfundo"),
        SLEEPBPM("sleepBPM", "LPMdormido"),
        DAYBPM("dayBPM", "LPMdía"),
        WAKINGBPM("wakingBPM", "LPMdespierto"),
        AWAKEHRV("hrv", "VFC"),
        SLEEPHRV("sleepHRV", "VFCdormido"),
        SPO2("SpO2Avg", "mediaSatOx"),
        RESPRATE("respAvg", "mediaResp");

        final String keys[];

        Data(String... keys) {
            this.keys = Arrays.copyOf(keys, keys.length);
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

        public double getMetric(Data metric) {
            String v = numericalValues.get(metric);
            if (v == null) return 0;
            try {
                double d = Double.parseDouble(v);
                if (metric == Data.EFFICIENCY) return Math.clamp(d, 0, 100);
                return d;
            } catch (NumberFormatException e) {
                String[] parts = v.split(":");
                if (parts.length == 3) {
                    return Integer.parseInt(parts[0]) + Integer.parseInt(parts[1]) / 60.0
                            + Integer.parseInt(parts[2]) / 3600.0;
                }
                return 0;
            }
        }
    }
}