package com.djauto.prueba;

import android.content.ComponentName;
import android.content.Context;
import android.media.session.MediaController;
import android.media.session.MediaSessionManager;
import android.service.notification.NotificationListenerService;

/**
 * Android only lets an app control other apps' media sessions if it has an enabled
 * notification listener. Notifications are never read. Because the system keeps this
 * service alive, it also hosts the remote control server while the switch is on.
 */
public class SessionAccessService extends NotificationListenerService {
    static final String YTM = "com.google.android.apps.youtube.music";
    private static SessionAccessService instance;

    private RemoteServer server;

    @Override
    public void onCreate() {
        super.onCreate();
        instance = this;
        sync();
    }

    @Override
    public void onDestroy() {
        instance = null;
        if (server != null) server.stop();
        server = null;
        super.onDestroy();
    }

    /** Applies the saved on/off switch. Call on the main thread. */
    static void applySwitch() {
        if (instance != null) instance.sync();
    }

    static boolean serving() {
        return instance != null && instance.server != null && instance.server.running();
    }

    private void sync() {
        boolean on = new Store(this).enabled();
        if (on && (server == null || !server.running())) {
            server = new RemoteServer(this);
            server.start();
        } else if (!on && server != null) {
            server.stop();
            server = null;
        }
    }

    /** YouTube Music's session, or null if it is closed. Throws SecurityException without access. */
    static MediaController youTubeMusic(Context context) {
        MediaSessionManager manager = context.getSystemService(MediaSessionManager.class);
        for (MediaController c : manager.getActiveSessions(
                new ComponentName(context, SessionAccessService.class))) {
            if (YTM.equals(c.getPackageName())) return c;
        }
        return null;
    }
}
