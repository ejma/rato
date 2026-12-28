package es.emiliomazuecos.rato;

import android.app.job.JobParameters;
import android.app.job.JobService;
import android.util.Log;

public class SyncJob extends JobService {
    @Override public boolean onStartJob(final JobParameters p) {
        new Thread(new Runnable() {
            @Override public void run() {
                try { Notifier.run(getApplicationContext(), true); } catch (Exception e) { Log.e("Rato", "sync", e); }
                jobFinished(p, false);
            }
        }).start();
        return true;
    }
    @Override public boolean onStopJob(JobParameters p) { return false; }
}
