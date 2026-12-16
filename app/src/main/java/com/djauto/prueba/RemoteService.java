package com.djauto.prueba;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.IBinder;
import android.provider.Settings;
import android.view.Gravity;
import android.view.WindowManager;
import android.widget.TextView;

/**
 * Runs the remote control server and shows a small badge over the map. The badge is needed:
 * since Android 17, music resumed while YouTube Music is in the background is silent unless the
 * app giving the order is visible on screen.
 */
public class RemoteService extends Service {
    private static final String CHANNEL = "remote";
    private static RemoteServer server;

    private TextView badge;

    static boolean serving() {
        return server != null && server.running();
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        getSystemService(NotificationManager.class).createNotificationChannel(
                new NotificationChannel(CHANNEL, "Control remoto", NotificationManager.IMPORTANCE_LOW));
        Notification notification = new Notification.Builder(this, CHANNEL)
                .setSmallIcon(android.R.drawable.ic_media_play)
                .setContentTitle("Control remoto encendido")
                .setContentIntent(PendingIntent.getActivity(this, 0,
                        new Intent(this, MainActivity.class), PendingIntent.FLAG_IMMUTABLE))
                .setOngoing(true)
                .build();
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(1, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
        } else {
            startForeground(1, notification);
        }
        showBadge();
        if (!serving()) {
            server = new RemoteServer(getApplicationContext());
            server.start();
        }
        return START_NOT_STICKY;
    }

    @Override
    public void onDestroy() {
        if (server != null) server.stop();
        server = null;
        if (badge != null) getSystemService(WindowManager.class).removeView(badge);
        badge = null;
        super.onDestroy();
    }

    private void showBadge() {
        if (badge != null || !Settings.canDrawOverlays(this)) return;
        int size = (int) (44 * getResources().getDisplayMetrics().density);
        GradientDrawable circle = new GradientDrawable();
        circle.setShape(GradientDrawable.OVAL);
        circle.setColor(Color.rgb(0xFC, 0xA3, 0x11));
        TextView view = new TextView(this);
        view.setText("DJ");
        view.setTextSize(13);
        view.setTextColor(Color.BLACK);
        view.setGravity(Gravity.CENTER);
        view.setBackground(circle);
        view.setContentDescription("Abrir DJ Auto");
        view.setOnClickListener(v -> startActivity(new Intent(this, MainActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)));

        WindowManager.LayoutParams params = new WindowManager.LayoutParams(size, size,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
                PixelFormat.TRANSLUCENT);
        params.gravity = Gravity.START | Gravity.CENTER_VERTICAL;
        params.alpha = 0.7f;
        getSystemService(WindowManager.class).addView(view, params);
        badge = view;
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
