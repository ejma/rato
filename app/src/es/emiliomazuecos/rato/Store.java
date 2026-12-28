package es.emiliomazuecos.rato;

import android.content.Context;
import android.util.AtomicFile;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** Un único archivo JSON en el almacenamiento privado de la app. */
final class Store {
    private static JSONObject state;
    private static TreeMap<LocalDate, Core.Day> live;

    private static File path(Context c) { return new File(c.getFilesDir(), "datos.json"); }

    static synchronized JSONObject state(Context c) throws JSONException {
        if (state != null) return state;
        File f = path(c);
        if (f.exists() || new File(f.getPath() + ".bak").exists()) {
            try {
                JSONObject s = new JSONObject(new String(new AtomicFile(f).readFully(), "UTF-8"));
                s.getJSONObject("days"); s.getJSONArray("goals"); s.getJSONObject("labels");
                return state = s;
            } catch (Exception e) {
                f.renameTo(new File(c.getFilesDir(), "datos-danados-" + System.currentTimeMillis() + ".json"));
            }
        }
        return state = Core.emptyState();
    }

    static synchronized void save(Context c) throws JSONException {
        AtomicFile f = new AtomicFile(path(c));
        FileOutputStream o = null;
        try {
            o = f.startWrite();
            o.write(state(c).toString().getBytes("UTF-8"));
            f.finishWrite(o);
        } catch (IOException e) {
            if (o != null) f.failWrite(o);
        }
    }

    /** full: recalcula los últimos 8 días; si no, solo hoy. Devuelve las apps abiertas ahora. */
    static synchronized Set<String> sync(Context c, boolean full) throws JSONException {
        Set<String> fg = new HashSet<String>();
        if (!Usage.allowed(c)) return fg;
        JSONObject st = state(c);
        ZoneId z = ZoneId.systemDefault();
        long now = System.currentTimeMillis();
        LocalDate today = Core.dateOf(now, z), first = full ? today.minusDays(8) : today;
        Map<String, String> apps = Usage.launchable(c);
        List<Core.Ev> ev = Usage.events(c, Core.dayStart(first, z) - (full ? 24 : 6) * 3_600_000L, now);
        if (ev.isEmpty()) return fg;
        TreeMap<LocalDate, Core.Day> d = Core.compute(ev, now, z, apps.keySet(), fg);
        Core.merge(st, d, first, ev.get(0).t, now, z);
        for (Map.Entry<String, String> e : apps.entrySet()) st.getJSONObject("labels").put(e.getKey(), e.getValue());
        if (full) live = d;
        save(c);
        return fg;
    }

    static synchronized String view(Context c) throws JSONException {
        JSONObject v = Core.view(state(c), live, System.currentTimeMillis(), ZoneId.systemDefault());
        JSONArray a = new JSONArray();
        for (String p : Usage.launchable(c).keySet()) a.put(p);
        return v.put("apps", a).put("perm", Usage.allowed(c)).put("notifPerm", Notifier.allowed(c)).toString();
    }
}
