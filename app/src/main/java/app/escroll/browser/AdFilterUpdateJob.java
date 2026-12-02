package app.escroll.browser;

import android.app.job.JobParameters;
import android.app.job.JobService;
import android.os.Handler;
import android.os.Looper;

import java.util.concurrent.atomic.AtomicBoolean;

public final class AdFilterUpdateJob extends JobService {
    private JobParameters running;
    private AtomicBoolean cancelled;

    @Override public boolean onStartJob(JobParameters params) {
        running = params;
        cancelled = new AtomicBoolean();
        Handler main = new Handler(Looper.getMainLooper());
        AdFilter.update(this, cancelled, () -> main.post(() -> {
            if (running == params) {
                running = null;
                jobFinished(params, false);
            }
        }));
        return true;
    }

    @Override public boolean onStopJob(JobParameters params) {
        if (running == params) {
            cancelled.set(true);
            running = null;
        }
        return true;
    }
}
