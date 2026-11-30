package cn.lianji.training;

import org.json.JSONObject;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.NavigableMap;
import java.util.TreeMap;
import java.util.TreeSet;

final class PlanWeeks {
    final NavigableMap<LocalDate, List<JSONObject>> byMonday = new TreeMap<>();

    PlanWeeks(List<JSONObject> sessions) {
        for (JSONObject session : sessions) {
            if (session.optBoolean("archived")) continue;
            LocalDate date = LocalDate.parse(Store.str(session, "date"));
            byMonday.computeIfAbsent(monday(date), key -> new ArrayList<>()).add(session);
        }
    }

    static LocalDate monday(LocalDate date) {
        return date.with(DayOfWeek.MONDAY);
    }

    LocalDate currentOrNext(LocalDate date) {
        if (byMonday.isEmpty()) return null;
        LocalDate next = byMonday.ceilingKey(monday(date));
        return next != null ? next : byMonday.lastKey();
    }

    static String label(List<JSONObject> sessions) {
        TreeSet<Integer> numbers = new TreeSet<>();
        for (JSONObject session : sessions) {
            int week = session.optInt("week");
            if (week > 0) numbers.add(week);
        }
        if (numbers.isEmpty()) return "未分周";
        List<String> labels = new ArrayList<>();
        for (int week : numbers) labels.add(String.valueOf(week));
        return "第" + String.join("、", labels) + "周";
    }
}
