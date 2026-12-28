package es.emiliomazuecos.rato;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.util.Log;

public class CheckReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context c, Intent i) {
        final Context app = c.getApplicationContext();
        final PendingResult r = goAsync();
        new Thread(new Runnable() {
            @Override public void run() {
                try { Notifier.run(app, false); } catch (Exception e) { Log.e("Rato", "check", e); }
                r.finish();
            }
        }).start();
    }
}
