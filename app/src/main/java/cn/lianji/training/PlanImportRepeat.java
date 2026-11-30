package cn.lianji.training;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;

/** A single dated week can optionally supply the remaining weeks of an existing schedule. */
final class PlanImportRepeat {
    private final List<JSONObject> source;
    private final LocalDate firstMonday;
    private int extraWeeks;

    PlanImportRepeat(List<JSONObject> source, List<JSONObject> existing) {
        this.source = source;
        firstMonday = source.isEmpty() ? null : date(source.get(0)).with(DayOfWeek.MONDAY);
        if (firstMonday == null) return;
        int week = source.get(0).optInt("week");
        for (JSONObject session : source) {
            if (!date(session).with(DayOfWeek.MONDAY).equals(firstMonday)
                    || session.optInt("week") != week) return;
        }
        LocalDate last = firstMonday;
        for (JSONObject session : existing) {
            if (session.optBoolean("archived")) continue;
            LocalDate day = date(session);
            if (day.isAfter(last)) last = day;
        }
        int weeks = (int) ChronoUnit.WEEKS.between(firstMonday, last);
        if (week > 0 && week + weeks <= 52) extraWeeks = weeks;
    }

    private static LocalDate date(JSONObject session) {
        return LocalDate.parse(Store.str(session, "date"));
    }

    boolean available() { return extraWeeks > 0; }

    LocalDate lastSunday() { return firstMonday.plusWeeks(extraWeeks).plusDays(6); }

    List<JSONObject> sessions() throws JSONException {
        List<JSONObject> result = new ArrayList<>(source);
        for (int offset = 1; offset <= extraWeeks; offset++) {
            for (JSONObject template : source) {
                JSONArray exercises = template.getJSONArray("exercises");
                JSONArray planned = new JSONArray();
                for (int i = 0; i < exercises.length(); i++) {
                    JSONObject fields = new JSONObject();
                    PlanOps.applyFields(fields, exercises.getJSONObject(i));
                    planned.put(fields);
                }
                JSONObject swim = new JSONObject().put("planned", Store.str(template.optJSONObject("swim"), "planned"));
                result.add(new JSONObject().put("date", date(template).plusWeeks(offset).toString())
                    .put("name", template.getString("name")).put("week", template.getInt("week") + offset)
                    .put("exercises", planned).put("swim", swim));
            }
        }
        return result;
    }
}
