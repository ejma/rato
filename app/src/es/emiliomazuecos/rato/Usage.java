package es.emiliomazuecos.rato;

import android.app.AppOpsManager;
import android.app.usage.UsageEvents;
import android.app.usage.UsageStatsManager;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.os.Build;
import android.os.Process;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/** Lectura del registro de uso que ya lleva Android. */
final class Usage {
    static boolean allowed(Context c) {
        AppOpsManager ops = (AppOpsManager) c.getSystemService(Context.APP_OPS_SERVICE);
        int m = Build.VERSION.SDK_INT >= 29
                ? ops.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), c.getPackageName())
                : ops.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), c.getPackageName());
        if (m == AppOpsManager.MODE_DEFAULT)
            return c.checkCallingOrSelfPermission("android.permission.PACKAGE_USAGE_STATS") == PackageManager.PERMISSION_GRANTED;
        return m == AppOpsManager.MODE_ALLOWED;
    }

    static List<Core.Ev> events(Context c, long from, long to) {
        List<Core.Ev> out = new ArrayList<Core.Ev>();
        UsageStatsManager u = (UsageStatsManager) c.getSystemService(Context.USAGE_STATS_SERVICE);
        UsageEvents q = u.queryEvents(from, to);
        if (q == null) return out;
        UsageEvents.Event e = new UsageEvents.Event();
        while (q.hasNextEvent()) {
            q.getNextEvent(e);
            out.add(new Core.Ev(e.getTimeStamp(), e.getEventType(), e.getPackageName(), e.getClassName()));
        }
        return out;
    }

    /** Apps con icono en el menú, por orden alfabético, sin la pantalla de inicio. */
    static Map<String, String> launchable(Context c) {
        PackageManager pm = c.getPackageManager();
        Set<String> home = new HashSet<String>();
        ResolveInfo def = pm.resolveActivity(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), PackageManager.MATCH_DEFAULT_ONLY);
        if (def != null && def.activityInfo != null) home.add(def.activityInfo.packageName);
        TreeMap<String, String> byName = new TreeMap<String, String>(java.text.Collator.getInstance());
        for (ResolveInfo r : pm.queryIntentActivities(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)) {
            String p = r.activityInfo.packageName;
            if (home.contains(p) || byName.containsValue(p)) continue;
            String l = String.valueOf(r.activityInfo.applicationInfo.loadLabel(pm)).trim();
            if (l.isEmpty()) l = p;
            byName.put(byName.containsKey(l) ? l + " (" + p + ")" : l, p);
        }
        Map<String, String> out = new java.util.LinkedHashMap<String, String>();
        for (Map.Entry<String, String> e : byName.entrySet()) out.put(e.getValue(), e.getKey());
        return out;
    }
}
