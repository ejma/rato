package es.emiliomazuecos.rato;

import android.Manifest;
import android.app.AlarmManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.job.JobInfo;
import android.app.job.JobScheduler;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Set;
import org.json.JSONException;

/** Avisos de objetivos y programación de las comprobaciones. */
final class Notifier {
    static final String CHANNEL = "objetivos";

    static boolean allowed(Context c) {
        NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
        return nm.areNotificationsEnabled() && (Build.VERSION.SDK_INT < 33
                || c.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED);
    }

    /** Cada hora, aunque no abras la app: guarda el historial antes de que Android lo borre. Sobrevive a los reinicios. */
    static void scheduleJob(Context c) {
        JobScheduler js = (JobScheduler) c.getSystemService(Context.JOB_SCHEDULER_SERVICE);
        if (js.getPendingJob(1) != null) return;
        js.schedule(new JobInfo.Builder(1, new ComponentName(c, SyncJob.class)).setPeriodic(3_600_000L).setPersisted(true).build());
    }

    /** Actualiza, avisa si toca y programa la siguiente comprobación. */
    static void run(Context c, boolean full) throws JSONException {
        synchronized (Store.class) {
            Set<String> fg = Store.sync(c, full);
            org.json.JSONObject st = Store.state(c);
            AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
            PendingIntent pi = PendingIntent.getBroadcast(c, 1, new Intent(c, CheckReceiver.class),
                    PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
            am.cancel(pi);
            if (!st.optBoolean("notify") || !allowed(c) || !Usage.allowed(c)) return;
            LocalDate today = LocalDate.now(ZoneId.systemDefault());
            List<Core.Alert> alerts = Core.alerts(st, today);
            Store.save(c);
            for (Core.Alert a : alerts) show(c, a);
            long wait = Core.nextCheck(st, today, fg);
            if (wait < 0) return;
            long at = System.currentTimeMillis() + wait;
            // RTC sin WAKEUP: no despierta el móvil, solo cuenta cuando ya lo estás usando
            if (Build.VERSION.SDK_INT < 31 || am.canScheduleExactAlarms()) am.setExact(AlarmManager.RTC, at, pi);
            else am.set(AlarmManager.RTC, at, pi);
        }
    }

    private static void show(Context c, Core.Alert a) {
        NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
        NotificationChannel ch = new NotificationChannel(CHANNEL, "Avisos de objetivos", NotificationManager.IMPORTANCE_HIGH);
        ch.setDescription("Cuando te acercas a un límite y cuando lo superas");
        ch.setSound(null, null);
        ch.enableVibration(true);
        nm.createNotificationChannel(ch);
        PendingIntent open = PendingIntent.getActivity(c, 2, new Intent(c, MainActivity.class), PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        nm.notify(a.goalId, 1, new Notification.Builder(c, CHANNEL).setSmallIcon(R.drawable.ic_aviso).setColor(0xFF1D2A33)
                .setContentTitle(a.title).setContentText(a.text).setContentIntent(open).setAutoCancel(true).build());
    }
}
