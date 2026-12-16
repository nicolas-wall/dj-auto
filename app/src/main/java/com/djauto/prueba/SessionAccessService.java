package com.djauto.prueba;

import android.service.notification.NotificationListenerService;

/**
 * Intentionally empty: Android only lets an app control other apps' media sessions
 * if it has an enabled notification listener. Notifications are never read.
 */
public class SessionAccessService extends NotificationListenerService {
}
