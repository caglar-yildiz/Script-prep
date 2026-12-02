package com.scriptprep.app;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.os.Build;
import android.os.IBinder;
import android.os.PowerManager;

import androidx.core.app.NotificationCompat;
import androidx.core.app.ServiceCompat;

/**
 * Keeps an import going while the user is in another app or the screen is off. Reading scanned
 * pages and having Gemini tidy them takes minutes, and Android soon freezes an app that left the
 * screen, so the work runs under a foreground service with a notification that shows how far it is
 * and can stop it. The work itself stays with {@link MainActivity}.
 */
public final class ImportService extends Service {
    private static final String CHANNEL = "imports";
    private static final int PROGRESS_ID = 4721;
    private static final int RESULT_ID = 4722;
    private static final String ACTION_STOP = "com.scriptprep.app.IMPORT_STOP";
    private static final String ACTION_UPDATE = "com.scriptprep.app.IMPORT_UPDATE";
    private static final String STATUS = "status";
    private static final String FRACTION = "fraction";
    /** Longest an import may keep the processor awake; a long scanned play takes a few minutes. */
    private static final long WAKE_LIMIT = 30 * 60 * 1000L;

    /** Set by the notification's stop button; the import checks it with its own cancel flag. */
    private static volatile boolean stopRequested;

    private PowerManager.WakeLock wakeLock;
    private String status = "";
    private float fraction = -1;

    /** Starts the service for an import that has just begun. */
    static void start(Context context, String status) {
        stopRequested = false;
        Intent intent = new Intent(context, ImportService.class).setAction(ACTION_UPDATE).putExtra(STATUS, status)
            .putExtra(FRACTION, -1f);
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent);
            } else {
                context.startService(intent);
            }
        } catch (RuntimeException refused) {
            // The system may refuse; the import still goes on while the app is open.
        }
    }

    /** Shows what the import is doing; {@code fraction} below 0 while how far it is is not known. */
    static void update(Context context, String status, float fraction) {
        NotificationManager manager = context.getSystemService(NotificationManager.class);
        if (manager != null && running) {
            manager.notify(PROGRESS_ID, progressNotification(context, status, fraction));
        }
    }

    /**
     * Ends the service. When the app is not on screen, {@code result} (or null) is shown as a
     * notification that opens it.
     */
    static void finish(Context context, String result) {
        context.stopService(new Intent(context, ImportService.class));
        if (result != null) {
            createChannel(context);
            NotificationManager manager = context.getSystemService(NotificationManager.class);
            if (manager != null) {
                manager.notify(RESULT_ID, new NotificationCompat.Builder(context, CHANNEL)
                    .setSmallIcon(R.drawable.ic_star)
                    .setContentTitle(context.getString(R.string.import_notification_title))
                    .setContentText(result)
                    .setStyle(new NotificationCompat.BigTextStyle().bigText(result))
                    .setAutoCancel(true)
                    .setContentIntent(openApp(context))
                    .build());
            }
        }
    }

    /** Clears the result notification once the app is back on screen. */
    static void clearResult(Context context) {
        NotificationManager manager = context.getSystemService(NotificationManager.class);
        if (manager != null) {
            manager.cancel(RESULT_ID);
        }
    }

    static boolean stopRequested() {
        return stopRequested;
    }

    private static volatile boolean running;

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null && ACTION_STOP.equals(intent.getAction())) {
            stopRequested = true;
            stopSelf();
            return START_NOT_STICKY;
        }
        if (intent != null) {
            status = intent.getStringExtra(STATUS) == null ? status : intent.getStringExtra(STATUS);
            fraction = intent.getFloatExtra(FRACTION, fraction);
        }
        createChannel(this);
        ServiceCompat.startForeground(this, PROGRESS_ID, progressNotification(this, status, fraction),
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q ? ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC : 0);
        running = true;
        if (wakeLock == null) {
            PowerManager power = getSystemService(PowerManager.class);
            if (power != null) {
                // With the screen off the processor would sleep between pages.
                wakeLock = power.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "ScriptPrep:import");
                wakeLock.setReferenceCounted(false);
                wakeLock.acquire(WAKE_LIMIT);
            }
        }
        return START_NOT_STICKY;
    }

    @Override
    public void onDestroy() {
        running = false;
        if (wakeLock != null && wakeLock.isHeld()) {
            wakeLock.release();
        }
        wakeLock = null;
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE);
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    private static void createChannel(Context context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationManager manager = context.getSystemService(NotificationManager.class);
            if (manager != null) {
                manager.createNotificationChannel(new NotificationChannel(CHANNEL,
                    context.getString(R.string.import_notification_channel), NotificationManager.IMPORTANCE_LOW));
            }
        }
    }

    /** Opens the app where it was, like the launcher does. */
    private static PendingIntent openApp(Context context) {
        Intent open = new Intent(context, MainActivity.class).setAction(Intent.ACTION_MAIN)
            .addCategory(Intent.CATEGORY_LAUNCHER)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
        return PendingIntent.getActivity(context, 0, open, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }

    private static Notification progressNotification(Context context, String status, float fraction) {
        PendingIntent stop = PendingIntent.getService(context, 2,
            new Intent(context, ImportService.class).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        return new NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_star)
            .setContentTitle(context.getString(R.string.import_notification_title))
            .setContentText(status)
            .setProgress(1000, Math.round(Math.max(0, fraction) * 1000), fraction < 0)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setContentIntent(openApp(context))
            .addAction(0, context.getString(R.string.studio_stop), stop)
            .build();
    }
}
