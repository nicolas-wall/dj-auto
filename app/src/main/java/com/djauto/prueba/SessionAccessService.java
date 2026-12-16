package com.djauto.prueba;

import android.content.ComponentName;
import android.content.Context;
import android.media.session.MediaController;
import android.media.session.MediaSessionManager;
import android.service.notification.NotificationListenerService;

/**
 * Android only lets an app control other apps' media sessions if it has an enabled
 * notification listener. Notifications are never read.
 */
public class SessionAccessService extends NotificationListenerService {
    static final String YTM = "com.google.android.apps.youtube.music";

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
