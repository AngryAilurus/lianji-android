package cn.lianji.training;

import org.json.*;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.*;

/** Plan mutations never discard recorded sets. Archived items remain in history/backups. */
public final class PlanOps {
    static final String STARTED_AT = "startedAt";
    static final String ENDED_AT = "endedAt";

    private PlanOps(){}
    static String s(JSONObject o,String key){return Store.str(o,key);}
    public static JSONObject blankSet()throws JSONException{return new JSONObject().put("weight","").put("quantity","").put("rir","").put("done",false);}
    public static boolean recorded(JSONObject set){return set.optBoolean("done")||!s(set,"weight").isEmpty()||!s(set,"quantity").isEmpty()||!s(set,"rir").isEmpty();}
    public static boolean hasActual(JSONObject e){JSONArray a=e.optJSONArray("actual");if(a!=null)for(int i=0;i<a.length();i++)if(recorded(a.optJSONObject(i)))return true;return false;}
    static boolean hasRecords(JSONObject session) {
        if (session.optLong(STARTED_AT) > 0) return true;
        JSONArray exercises = session.optJSONArray("exercises");
        if (exercises != null) {
            for (int i = 0; i < exercises.length(); i++) {
                if (hasActual(exercises.optJSONObject(i))) return true;
            }
        }
        JSONObject swim = session.optJSONObject("swim");
        for (String field : new String[]{"minutes", "distance", "rpe", "sleep", "note"}) {
            if (!s(swim, field).isEmpty()) return true;
        }
        return false;
    }
    static boolean startWorkout(JSONObject session, long now) throws JSONException {
        if (session.optBoolean("archived") || session.optLong(STARTED_AT) > 0
                || completesSession(session, -1, -1)) return false;
        session.put(STARTED_AT, now);
        return true;
    }

    static boolean updateWorkoutCompletion(JSONObject session, boolean wasComplete, long now) throws JSONException {
        boolean complete = completesSession(session, -1, -1);
        if (complete && !wasComplete && session.optLong(STARTED_AT) > 0) {
            session.put(ENDED_AT, now);
        }
        return complete;
    }

    /** Whether all active sets will be done after saving the selected set; -1 checks current state. */
    public static boolean completesSession(JSONObject session,int exerciseIndex,int setIndex){
        JSONArray es=session.optJSONArray("exercises");if(es==null)return false;boolean any=false,selected=exerciseIndex<0;
        for(int i=0;i<es.length();i++){JSONObject e=es.optJSONObject(i);if(e.optBoolean("archived"))continue;JSONArray sets=e.optJSONArray("actual");if(sets==null)continue;
            for(int j=0;j<sets.length();j++){any=true;if(i==exerciseIndex&&j==setIndex){selected=true;continue;}if(!sets.optJSONObject(j).optBoolean("done"))return false;}
        }return any&&selected;
    }
    public static int activeCount(JSONObject session){int n=0;JSONArray es=session.optJSONArray("exercises");for(int i=0;i<es.length();i++)if(!es.optJSONObject(i).optBoolean("archived"))n++;return n;}
    public static void validateExercise(JSONObject e)throws Exception{
        if(s(e,"name").trim().isEmpty()||s(e,"name").length()>100)throw new Exception("动作名称请填写1–100字");
        int sets=e.getInt("sets"),low=e.getInt("low"),high=e.getInt("high"),rest=e.getInt("rest");
        if(sets<1||sets>30)throw new Exception("计划组数请输入1–30");
        if(low<1||high<low||high>10000)throw new Exception("数量下限应大于0，上限不小于下限，最大10000");
        if(rest<0||rest>1800)throw new Exception("休息请输入0–1800秒");
        if(!Arrays.asList("次","秒","米").contains(s(e,"unit")))throw new Exception("单位请选择次、秒或米");
        String rir=s(e,"rir");if(!rir.isEmpty()&&(!rir.matches("\\d+")||Integer.parseInt(rir)>10))throw new Exception("目标RIR请输入0–10，或留空");
    }
    public static JSONObject newExercise(JSONObject fields)throws Exception{
        validateExercise(fields);JSONObject out=Store.cloneJson(fields);out.put("id","plan-"+UUID.randomUUID()).put("archived",false);
        JSONArray actual=new JSONArray();for(int i=0;i<out.getInt("sets");i++)actual.put(blankSet());out.put("actual",actual);return out;
    }
    static void applyFields(JSONObject target,JSONObject fields)throws JSONException{for(String k:new String[]{"name","sets","low","high","unit","rir","rest","load","note"})target.put(k,fields.opt(k));}
    /** Keep the highest occupied index and all its gaps, including RIR=0 and text. */
    public static void resize(JSONObject e,int count)throws JSONException{
        JSONArray old=e.optJSONArray("actual");int keep=count;if(old!=null)for(int i=0;i<old.length();i++)if(recorded(old.optJSONObject(i)))keep=Math.max(keep,i+1);
        JSONArray next=new JSONArray();for(int i=0;i<keep;i++)next.put(old!=null&&i<old.length()?old.getJSONObject(i):blankSet());e.put("actual",next).put("sets",count);
    }
    public static void edit(JSONObject session,int index,JSONObject fields)throws Exception{
        validateExercise(fields);JSONArray es=session.getJSONArray("exercises");JSONObject old=es.getJSONObject(index);
        boolean replacement=!s(old,"name").equals(s(fields,"name"))||!s(old,"unit").equals(s(fields,"unit"));
        if(replacement&&hasActual(old)){
            JSONObject fresh=newExercise(fields);JSONArray next=new JSONArray();for(int i=0;i<es.length();i++){if(i==index){next.put(fresh);old.put("archived",true);}next.put(es.getJSONObject(i));}session.put("exercises",next);
        }else{applyFields(old,fields);resize(old,fields.getInt("sets"));}
    }
    public static void remove(JSONObject session,int index)throws Exception{
        JSONArray es=session.getJSONArray("exercises");JSONObject e=es.getJSONObject(index);
        if(hasActual(e))e.put("archived",true);else es.remove(index);
    }
    public static void move(JSONObject session,int index,int delta)throws JSONException{
        JSONArray es=session.getJSONArray("exercises");int other=index+delta;if(other<0||other>=es.length())return;Object a=es.get(index),b=es.get(other);es.put(index,b);es.put(other,a);
    }
    static void reorderExercises(JSONObject session, int from, int to) throws JSONException {
        JSONArray exercises = session.getJSONArray("exercises");
        if (exercises.getJSONObject(from).optBoolean("archived")
                || exercises.getJSONObject(to).optBoolean("archived")) {
            throw new JSONException("只能调整计划中的动作顺序");
        }
        if (from == to) return;
        List<Integer> slots = new ArrayList<>();
        List<JSONObject> actions = new ArrayList<>();
        for (int i = Math.min(from, to); i <= Math.max(from, to); i++) {
            JSONObject exercise = exercises.getJSONObject(i);
            if (exercise.optBoolean("archived")) continue;
            slots.add(i);
            actions.add(exercise);
        }
        Collections.rotate(actions, from < to ? -1 : 1);
        for (int i = 0; i < slots.size(); i++) exercises.put(slots.get(i), actions.get(i));
    }
    public static JSONObject copy(JSONObject old,int id,String date)throws Exception{
        LocalDate.parse(date);JSONObject out=Store.cloneJson(old);out.put("id",id).put("date",date).put("updatedAt",0).put("archived",false);
        out.remove(STARTED_AT);
        out.remove(ENDED_AT);
        JSONArray es=new JSONArray(),source=old.getJSONArray("exercises");for(int i=0;i<source.length();i++)if(!source.getJSONObject(i).optBoolean("archived"))es.put(newExercise(source.getJSONObject(i)));out.put("exercises",es);
        out.put("swim",new JSONObject().put("planned",s(old.optJSONObject("swim"),"planned")));return out;
    }
    public static String key(JSONObject session){return s(session,"date")+"\n"+s(session,"name");}
    /** Build a complete preview in memory. Nothing is written before confirmation. */
    public static final class ImportBatch {
        public final List<JSONObject> sessions = new ArrayList<>();
        public int added, updated, archived, unchanged, protectedSessions, exercises, filled, conflicts;
        public String firstDate, endDate;
    }

    public static ImportBatch prepare(Store store, List<JSONObject> incoming, boolean includeActual) throws Exception {
        return prepare(store, incoming, includeActual, false);
    }

    public static ImportBatch prepare(Store store, List<JSONObject> incoming, boolean includeActual,
            boolean replace) throws Exception {
        ImportBatch batch = new ImportBatch();
        if (incoming.isEmpty()) return batch;
        Set<String> incomingKeys = new HashSet<>();
        LocalDate first = null, last = null;
        for (JSONObject plan : incoming) {
            LocalDate date = LocalDate.parse(plan.getString("date"));
            if (first == null || date.isBefore(first)) first = date;
            if (last == null || date.isAfter(last)) last = date;
            if (!incomingKeys.add(key(plan))) throw new Exception("导入数据包含重复训练日，请检查表格");
        }
        batch.firstDate = first.toString();
        batch.endDate = last.with(DayOfWeek.SUNDAY).toString();
        String firstMonday = first.with(DayOfWeek.MONDAY).toString();

        Map<String, JSONObject> matches = new HashMap<>();
        int nextId = 1000;
        for (JSONObject local : store.list("session")) {
            nextId = Math.max(nextId, local.getInt("id") + 1);
            if (local.optBoolean("archived")) continue;
            String date = local.getString("date");
            if (incomingKeys.contains(key(local))) {
                if (matches.put(key(local), local) != null) {
                    throw new Exception("本机有同日期同名训练，请先修改名称以明确导入目标：" + date + " " + s(local, "name"));
                }
            } else if (replace && date.compareTo(batch.endDate) <= 0
                    && (date.compareTo(first.toString()) >= 0
                        || (date.compareTo(firstMonday) >= 0 && !hasRecords(local) && local.optLong(ENDED_AT) == 0))) {
                if (date.compareTo(batch.firstDate) < 0) batch.firstDate = firstMonday;
                // list() returns detached objects. The archive, history and checkpoint commit together.
                batch.sessions.add(local.put("archived", true));
                batch.archived++;
            }
        }

        for (JSONObject plan : incoming) {
            JSONObject before = matches.get(key(plan));
            JSONObject target = before == null
                ? new JSONObject().put("id", nextId++).put("date", plan.getString("date"))
                    .put("name", plan.getString("name")).put("exercises", new JSONArray()).put("swim", new JSONObject())
                : Store.cloneJson(before);
            boolean protect = replace && before != null && (hasRecords(before) || before.optLong(ENDED_AT) > 0);
            if (protect) {
                batch.protectedSessions++;
            } else {
                target.put("week", plan.optInt("week", target.optInt("week", 0)));
                JSONObject swim = target.optJSONObject("swim");
                if (swim == null) swim = new JSONObject();
                String planned = s(plan.optJSONObject("swim"), "planned");
                if (replace || !planned.isEmpty()) swim.put("planned", planned);
                target.put("swim", swim);
            }
            JSONArray rows = plan.getJSONArray("exercises");
            Set<String> used = new HashSet<>();
            JSONArray ordered = new JSONArray();
            for (int i = 0; i < rows.length(); i++) {
                JSONObject in = rows.getJSONObject(i);
                validateExercise(in);
                batch.exercises++;
                JSONArray exercises = target.getJSONArray("exercises");
                int index = findImportMatch(exercises, in, used, protect);
                JSONObject dest;
                if (protect) {
                    if (index >= 0) {
                        dest = exercises.getJSONObject(index);
                    } else {
                        if (!includeActual || !hasActual(in)) continue;
                        // An Excel-only record belongs in history without adding a planned action.
                        dest = newExercise(in).put("archived", true);
                        exercises.put(dest);
                    }
                } else if (index < 0) {
                    dest = newExercise(in);
                    exercises.put(dest);
                } else {
                    edit(target, index, in);
                    dest = target.getJSONArray("exercises").getJSONObject(index);
                }
                used.add(dest.getString("id"));
                ordered.put(dest);
                if (includeActual) fillActual(dest, in, batch);
            }
            if (replace && !protect) {
                JSONArray previous = target.getJSONArray("exercises");
                for (int i = 0; i < previous.length(); i++) {
                    JSONObject exercise = previous.getJSONObject(i);
                    if (exercise.optBoolean("archived")) ordered.put(exercise);
                }
                target.put("exercises", ordered);
            }
            boolean changed = before == null || !before.toString().equals(target.toString());
            if (before == null) batch.added++;
            else if (changed || !replace) batch.updated++;
            else batch.unchanged++;
            if (changed || !replace) batch.sessions.add(target);
        }
        return batch;
    }

    private static int findImportMatch(JSONArray exercises, JSONObject in, Set<String> used, boolean protect)
            throws JSONException {
        String sourceId = s(in, "sourceExerciseId");
        int activeMatch = -1, historicalMatch = -1;
        for (int i = 0; i < exercises.length(); i++) {
            JSONObject candidate = exercises.getJSONObject(i);
            String id = candidate.getString("id");
            boolean archived = candidate.optBoolean("archived");
            if (used.contains(id) || (archived && !protect)) continue;
            boolean sameName = s(candidate, "name").equals(s(in, "name"));
            if (protect && (!sameName || !s(candidate, "unit").equals(s(in, "unit")))) continue;
            if (!sourceId.isEmpty() && (sourceId.equals(id) || sourceId.equals(s(candidate, "sourceExerciseId")))) return i;
            if (!sameName) continue;
            if (!archived && activeMatch < 0) activeMatch = i;
            if (archived && historicalMatch < 0) historicalMatch = i;
        }
        return activeMatch >= 0 ? activeMatch : historicalMatch;
    }

    private static void fillActual(JSONObject dest, JSONObject in, ImportBatch batch) throws JSONException {
        JSONArray source = in.optJSONArray("actual"), actual = dest.getJSONArray("actual");
        if (source == null) return;
        for (int i = 0; i < source.length(); i++) {
            JSONObject from = source.getJSONObject(i);
            if (!recorded(from)) continue;
            while (actual.length() <= i) actual.put(blankSet());
            JSONObject to = actual.getJSONObject(i);
            for (String field : new String[]{"weight", "quantity", "rir"}) {
                String value = s(from, field), local = s(to, field);
                if (value.isEmpty()) continue;
                if (local.isEmpty()) {
                    to.put(field, value);
                    batch.filled++;
                } else if (!local.equals(value)) {
                    batch.conflicts++;
                }
            }
            if (!s(to, "quantity").isEmpty() && from.optBoolean("done")) to.put("done", true);
        }
    }
}
