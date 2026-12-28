package es.emiliomazuecos.rato;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** Toda la lógica de Rato, sin dependencias de Android para poder probarla en un ordenador. */
final class Core {
    // Mismos valores que android.app.usage.UsageEvents.Event
    static final int RESUMED = 1, PAUSED = 2, SCREEN_OFF = 16, UNLOCKED = 18, STOPPED = 23,
            SHUTDOWN = 26, STARTUP = 27;
    static final long MIN = 60_000L;
    static final double NEAR = 0.8;
    static final String ALL = "*";

    static final class Ev {
        final long t; final int type; final String p, c;
        Ev(long t, int type, String p, String c) {
            this.t = t; this.type = type; this.p = p == null ? "" : p; this.c = c == null ? "" : c;
        }
    }

    static final class Day {
        final Map<String, long[]> apps = new HashMap<String, long[]>(); // pkg -> {ms, aperturas}
        final Map<String, List<long[]>> segs = new HashMap<String, List<long[]>>(); // ms desde medianoche
        final long[] hours = new long[24];
        int unlocks;
        long[] app(String p) {
            long[] a = apps.get(p);
            if (a == null) { a = new long[2]; apps.put(p, a); }
            return a;
        }
        long total() { long s = 0; for (long[] a : apps.values()) s += a[0]; return s; }
    }

    static long dayStart(LocalDate d, ZoneId z) { return d.atStartOfDay(z).toInstant().toEpochMilli(); }
    static LocalDate dateOf(long t, ZoneId z) { return Instant.ofEpochMilli(t).atZone(z).toLocalDate(); }

    // ---------- 1. De eventos del sistema a tiempo por app y día ----------

    static final class Tracker {
        final ZoneId z; final Set<String> include;
        final TreeMap<LocalDate, Day> days = new TreeMap<LocalDate, Day>();
        final Map<String, Set<String>> open = new HashMap<String, Set<String>>();
        final Map<String, Long> since = new HashMap<String, Long>();
        final Map<String, Integer> pendingStop = new HashMap<String, Integer>();
        String last;

        Tracker(ZoneId z, Set<String> include) { this.z = z; this.include = include; }

        Day day(LocalDate d) {
            Day x = days.get(d);
            if (x == null) { x = new Day(); days.put(d, x); }
            return x;
        }
        boolean counts(String p) { return include == null || include.contains(p); }

        void close(String p, long t) {
            Long s = since.remove(p);
            open.remove(p);
            if (s == null || t <= s || !counts(p)) return;
            long a = s;
            while (a < t) {
                ZonedDateTime za = Instant.ofEpochMilli(a).atZone(z);
                LocalDate d = za.toLocalDate();
                long d0 = dayStart(d, z), d1 = dayStart(d.plusDays(1), z);
                long b = Math.min(t, d1);
                Day day = day(d);
                day.app(p)[0] += b - a;
                List<long[]> l = day.segs.get(p);
                if (l == null) { l = new ArrayList<long[]>(); day.segs.put(p, l); }
                l.add(new long[]{a - d0, b - d0});
                long h = a;
                while (h < b) {
                    ZonedDateTime zh = Instant.ofEpochMilli(h).atZone(z);
                    long next = h + 3_600_000L - (zh.getMinute() * 60_000L + zh.getSecond() * 1000L + zh.getNano() / 1_000_000L);
                    long e = Math.min(b, next);
                    day.hours[zh.getHour()] += e - h;
                    h = e;
                }
                a = b;
            }
        }
        void closeAll(long t) {
            for (String p : new ArrayList<String>(since.keySet())) close(p, t);
            pendingStop.clear();
            last = null;
        }
        void on(Ev e, long prev) {
            String k = e.p + "/" + e.c;
            switch (e.type) {
                case RESUMED: {
                    Set<String> s = open.get(e.p);
                    if (s == null) { s = new HashSet<String>(); open.put(e.p, s); }
                    if (s.isEmpty()) {
                        since.put(e.p, e.t);
                        if (!e.p.equals(last) && counts(e.p)) day(dateOf(e.t, z)).app(e.p)[1]++;
                    }
                    s.add(e.c);
                    last = e.p;
                    break;
                }
                case PAUSED: {
                    Set<String> s = open.get(e.p);
                    if (s != null && s.remove(e.c)) {
                        Integer n = pendingStop.get(k);
                        pendingStop.put(k, n == null ? 1 : n + 1);
                        if (s.isEmpty()) close(e.p, e.t);
                    }
                    break;
                }
                case STOPPED: {
                    // Normalmente llega tras PAUSED; si no lo hubo (cierre forzado), cierra la sesión.
                    Integer n = pendingStop.get(k);
                    if (n != null && n > 0) { pendingStop.put(k, n - 1); break; }
                    Set<String> s = open.get(e.p);
                    if (s != null && s.remove(e.c) && s.isEmpty()) close(e.p, e.t);
                    break;
                }
                case SCREEN_OFF: case SHUTDOWN: closeAll(e.t); break;
                case STARTUP: closeAll(prev); break; // se apagó sin avisar: vale hasta el último evento
                case UNLOCKED: day(dateOf(e.t, z)).unlocks++; break;
                default:
            }
        }
    }

    /** include = apps que cuentan (null = todas). foreground recibe las que siguen abiertas en "now". */
    static TreeMap<LocalDate, Day> compute(List<Ev> evs, long now, ZoneId z, Set<String> include, Set<String> foreground) {
        Tracker tr = new Tracker(z, include);
        long prev = evs.isEmpty() ? now : evs.get(0).t;
        for (Ev e : evs) { tr.on(e, prev); prev = e.t; }
        if (foreground != null) foreground.addAll(tr.since.keySet());
        tr.closeAll(now);
        return tr.days;
    }

    // ---------- 2. Historial propio ----------

    static JSONObject emptyState() throws JSONException {
        return new JSONObject().put("v", 1).put("days", new JSONObject()).put("labels", new JSONObject())
                .put("goals", new JSONArray()).put("notify", false).put("sent", new JSONObject());
    }

    static JSONObject dayJson(Day d) throws JSONException {
        JSONObject a = new JSONObject();
        for (Map.Entry<String, long[]> e : d.apps.entrySet())
            a.put(e.getKey(), new JSONArray().put(e.getValue()[0]).put(e.getValue()[1]));
        JSONArray h = new JSONArray();
        for (long x : d.hours) h.put(x);
        return new JSONObject().put("a", a).put("h", h).put("u", d.unlocks);
    }

    static long total(JSONObject day) {
        return day == null ? 0 : used(day, null);
    }
    static long used(JSONObject day, JSONArray apps) {
        JSONObject a = day.optJSONObject("a");
        if (a == null) return 0;
        long s = 0;
        if (apps == null || ALL.equals(apps.optString(0))) {
            for (Iterator<String> it = a.keys(); it.hasNext(); ) s += a.optJSONArray(it.next()).optLong(0);
        } else {
            for (int i = 0; i < apps.length(); i++) {
                JSONArray x = a.optJSONArray(apps.optString(i));
                if (x != null) s += x.optLong(0);
            }
        }
        return s;
    }

    /** Guarda los días calculados. Android borra sus eventos a los pocos días, así que nunca se pisa un día por otro con menos datos. */
    static void merge(JSONObject st, TreeMap<LocalDate, Day> days, LocalDate first, long oldest, long now, ZoneId z) throws JSONException {
        JSONObject all = st.getJSONObject("days");
        LocalDate today = dateOf(now, z);
        for (LocalDate d = first; !d.isAfter(today); d = d.plusDays(1)) {
            Day n = days.get(d);
            if (n == null) n = new Day();
            JSONObject old = all.optJSONObject(d.toString());
            if (d.equals(today)) { all.put(d.toString(), dayJson(n)); continue; }
            if (oldest >= dayStart(d, z)) continue; // día incompleto: los eventos empiezan a mitad
            if (old == null || n.total() >= total(old)) all.put(d.toString(), dayJson(n));
        }
    }

    // ---------- 3. Objetivos ----------

    static JSONObject versionFor(JSONObject goal, String date) {
        JSONArray v = goal.optJSONArray("v");
        JSONObject r = null;
        for (int i = 0; v != null && i < v.length(); i++)
            if (v.optJSONObject(i).optString("from").compareTo(date) <= 0) r = v.optJSONObject(i);
        return r;
    }

    /** Un objetivo mide tiempo (en ms) o, si metric es "unlocks", desbloqueos del móvil. */
    static boolean unlocks(JSONObject ver) { return "unlocks".equals(ver.optString("metric")); }
    static long measure(JSONObject day, JSONObject ver) {
        return unlocks(ver) ? day.optLong("u") : used(day, ver.optJSONArray("apps"));
    }

    /** Media de los hasta 7 días anteriores a d con datos; -1 si no hay ninguno. */
    static long average(JSONObject days, LocalDate d, JSONObject ver) {
        long s = 0; int n = 0;
        for (int i = 1; i <= 7; i++) {
            JSONObject x = days.optJSONObject(d.minusDays(i).toString());
            if (x != null) { s += measure(x, ver); n++; }
        }
        return n == 0 ? -1 : s / n;
    }

    /** Límite que rige ese día, en ms o desbloqueos; -1 si aún no se puede calcular. */
    static long target(JSONObject days, JSONObject ver, LocalDate d) {
        if ("beat".equals(ver.optString("mode"))) {
            long avg = average(days, d, ver);
            if (avg < 0) return -1;
            long t = avg * (100 - ver.optInt("pct")) / 100;
            return unlocks(ver) ? Math.max(5, t) : Math.max(5 * MIN, t / MIN * MIN);
        }
        if (unlocks(ver)) return ver.optInt("n");
        return ver.optInt("min") * MIN;
    }

    static void saveGoal(JSONObject st, JSONObject in, LocalDate today, String newId) throws JSONException {
        JSONArray apps = in.optJSONArray("apps");
        String name = in.optString("name").trim();
        boolean beat = "beat".equals(in.optString("mode")), unl = unlocks(in);
        if (unl) apps = new JSONArray().put(ALL);
        int n = in.optInt("n");
        int min = in.optInt("min"), pct = in.optInt("pct");
        if (apps == null || apps.length() == 0 || name.isEmpty()) throw new JSONException("objetivo sin apps o sin nombre");
        if (unl && !beat && (n < 1 || n > 999)) throw new JSONException("desbloqueos fuera de rango");
        if (!unl && !beat && (min < 1 || min > 1440)) throw new JSONException("minutos fuera de rango");
        if (beat && (pct < 0 || pct > 90)) throw new JSONException("porcentaje fuera de rango");
        JSONObject ver = new JSONObject().put("from", today.toString()).put("apps", apps)
                .put("mode", beat ? "beat" : "limit").put("min", min).put("pct", pct);
        if (unl) ver.put("metric", "unlocks").put("n", n);
        JSONArray goals = st.getJSONArray("goals");
        String id = in.optString("id");
        for (int i = 0; i < goals.length(); i++) {
            JSONObject g = goals.getJSONObject(i);
            if (!g.optString("id").equals(id)) continue;
            JSONArray v = g.getJSONArray("v");
            int last = v.length() - 1;
            if (v.getJSONObject(last).optString("from").equals(today.toString())) v.put(last, ver);
            else v.put(ver);
            g.put("name", name);
            JSONObject sent = st.optJSONObject("sent");
            if (sent != null) sent.remove(id); // con límite nuevo, puede volver a avisar hoy
            return;
        }
        goals.put(new JSONObject().put("id", newId).put("name", name).put("v", new JSONArray().put(ver)));
    }

    static void deleteGoal(JSONObject st, String id) throws JSONException {
        JSONArray out = new JSONArray(), goals = st.getJSONArray("goals");
        for (int i = 0; i < goals.length(); i++)
            if (!goals.getJSONObject(i).optString("id").equals(id)) out.put(goals.getJSONObject(i));
        st.put("goals", out);
    }

    /** "ok", "near", "over" o "none" (sin datos o anterior al objetivo). */
    static JSONObject goalDay(JSONObject days, JSONObject goal, LocalDate d, boolean live) throws JSONException {
        JSONObject r = new JSONObject().put("d", d.toString()).put("s", "none");
        JSONObject ver = versionFor(goal, d.toString()), day = days.optJSONObject(d.toString());
        if (ver == null || day == null) return r;
        long t = target(days, ver, d), u = measure(day, ver);
        r.put("used", u).put("target", t);
        if (t < 0) return r;
        return r.put("s", u > t ? "over" : live && u >= t * NEAR ? "near" : "ok");
    }

    static JSONObject goalView(JSONObject days, JSONObject goal, LocalDate today) throws JSONException {
        JSONArray v = goal.getJSONArray("v");
        JSONObject ver = v.getJSONObject(v.length() - 1), now = goalDay(days, goal, today, true);
        JSONArray week = new JSONArray();
        for (int i = 6; i >= 1; i--) week.put(goalDay(days, goal, today.minusDays(i), false));
        week.put(now);
        // La racha cuenta días terminados; pasarse hoy la corta. Un día sin datos ni suma ni rompe.
        int run = 0, best = 0, met = 0, done = 0;
        for (LocalDate d = LocalDate.parse(v.getJSONObject(0).getString("from")); d.isBefore(today); d = d.plusDays(1)) {
            String s = goalDay(days, goal, d, false).getString("s");
            if (s.equals("ok")) { run++; met++; done++; } else if (s.equals("over")) { run = 0; done++; }
            best = Math.max(best, run);
        }
        if (now.getString("s").equals("over")) run = 0;
        return new JSONObject().put("id", goal.getString("id")).put("name", goal.getString("name"))
                .put("apps", ver.getJSONArray("apps")).put("mode", ver.getString("mode"))
                .put("min", ver.optInt("min")).put("pct", ver.optInt("pct"))
                .put("metric", unlocks(ver) ? "unlocks" : "time").put("n", ver.optInt("n"))
                .put("today", now).put("week", week).put("streak", run).put("best", best)
                .put("met", met).put("done", done);
    }

    // ---------- 4. Avisos ----------

    static final class Alert { String goalId, title, text; }

    /** Devuelve los avisos que toca mandar y los anota para no repetirlos hoy. */
    static List<Alert> alerts(JSONObject st, LocalDate today) throws JSONException {
        List<Alert> out = new ArrayList<Alert>();
        JSONObject sent = st.optJSONObject("sent");
        if (sent == null || !today.toString().equals(sent.optString("date"))) {
            sent = new JSONObject().put("date", today.toString());
            st.put("sent", sent);
        }
        JSONArray goals = st.getJSONArray("goals");
        for (int i = 0; i < goals.length(); i++) {
            JSONObject g = goals.getJSONObject(i), r = goalDay(st.getJSONObject("days"), g, today, true);
            int level = r.getString("s").equals("over") ? 2 : r.getString("s").equals("near") ? 1 : 0;
            String id = g.getString("id");
            if (level <= sent.optInt(id)) continue;
            sent.put(id, level);
            Alert a = new Alert();
            a.goalId = id;
            long t = r.getLong("target"), u = r.getLong("used");
            if (unlocks(versionFor(g, today.toString()))) {
                a.title = g.getString("name") + (level == 2 ? ": límite superado" : t == u ? ": has llegado al límite"
                        : t - u == 1 ? ": queda 1" : ": quedan " + (t - u));
                a.text = "Llevas " + u + " de " + t + (t == 1 ? " desbloqueo hoy." : " desbloqueos hoy.");
            } else if (level == 2) {
                a.title = g.getString("name") + ": límite superado";
                a.text = "Llevas " + dur(u) + " y tu límite de hoy son " + dur(t) + ".";
            } else {
                long left = Math.max(1, Math.round((t - u) / (double) MIN));
                a.title = g.getString("name") + (left == 1 ? ": queda " : ": quedan ") + dur(left * MIN);
                a.text = "Llevas " + dur(u) + " de " + dur(t) + ".";
            }
            out.add(a);
        }
        return out;
    }

    /** Milisegundos hasta que merezca la pena volver a mirar; -1 si hoy ya no hay nada que avisar. */
    static long nextCheck(JSONObject st, LocalDate today, Set<String> foreground) throws JSONException {
        long best = -1;
        JSONObject sent = st.optJSONObject("sent");
        JSONArray goals = st.getJSONArray("goals");
        for (int i = 0; i < goals.length(); i++) {
            JSONObject g = goals.getJSONObject(i), r = goalDay(st.getJSONObject("days"), g, today, true);
            if (r.getString("s").equals("none")) continue;
            int level = sent == null ? 0 : sent.optInt(g.getString("id"));
            if (level >= 2) continue;
            long t = r.getLong("target"), u = r.getLong("used");
            long left = (level == 1 ? t : (long) (t * NEAR)) - u;
            if (unlocks(versionFor(g, today.toString()))) {
                // No se puede prever cuándo desbloquearás: se mira más a menudo si falta poco
                long w = (left <= 3 ? 2 : 5) * MIN;
                if (best < 0 || w < best) best = w;
                continue;
            }
            JSONArray apps = versionFor(g, today.toString()).getJSONArray("apps");
            boolean inUse = ALL.equals(apps.optString(0));
            for (int k = 0; k < apps.length(); k++) inUse |= foreground.contains(apps.optString(k));
            long wait = Math.max(left + 1500, inUse ? 15_000 : 5 * MIN);
            if (best < 0 || wait < best) best = wait;
        }
        return best;
    }

    static String dur(long ms) {
        long m = ms / MIN;
        if (m < 1) return ms > 0 ? "menos de 1 min" : "0 min";
        if (m < 60) return m + " min";
        return (m / 60) + " h" + (m % 60 == 0 ? "" : " " + (m % 60) + " min");
    }

    // ---------- 5. Lo que pinta la pantalla ----------

    static JSONObject view(JSONObject st, TreeMap<LocalDate, Day> live, long now, ZoneId z) throws JSONException {
        LocalDate today = dateOf(now, z);
        JSONObject days = st.getJSONObject("days");
        JSONObject out = new JSONObject().put("today", today.toString()).put("now", now - dayStart(today, z))
                .put("days", days).put("labels", st.getJSONObject("labels")).put("notify", st.optBoolean("notify"));

        // Media a esta misma hora en los 7 días anteriores
        ZonedDateTime zn = Instant.ofEpochMilli(now).atZone(z);
        double frac = (zn.getMinute() * 60 + zn.getSecond()) / 3600.0;
        double sum = 0; int n = 0;
        for (int i = 1; i <= 7; i++) {
            JSONObject d = days.optJSONObject(today.minusDays(i).toString());
            JSONArray h = d == null ? null : d.optJSONArray("h");
            if (h == null) continue;
            for (int k = 0; k < zn.getHour(); k++) sum += h.optLong(k);
            sum += h.optLong(zn.getHour()) * frac;
            n++;
        }
        out.put("avgNow", n >= 3 ? Math.round(sum / n) : -1);

        JSONObject segs = new JSONObject();
        if (live != null) for (int i = 0; i < 7; i++) {
            Day d = live.get(today.minusDays(i));
            JSONObject s = new JSONObject();
            if (d != null) for (Map.Entry<String, List<long[]>> e : d.segs.entrySet()) {
                JSONArray a = new JSONArray();
                for (long[] x : e.getValue()) a.put(x[0] / 1000).put(x[1] / 1000);
                s.put(e.getKey(), a);
            }
            segs.put(today.minusDays(i).toString(), s);
        }
        out.put("segs", segs);

        JSONArray gv = new JSONArray(), goals = st.getJSONArray("goals");
        for (int i = 0; i < goals.length(); i++) gv.put(goalView(days, goals.getJSONObject(i), today));
        return out.put("goals", gv);
    }
}
