package com.djauto.prueba;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.ComponentName;
import android.content.Intent;
import android.media.MediaMetadata;
import android.media.session.MediaController;
import android.media.session.MediaSessionManager;
import android.media.session.PlaybackState;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

public class MainActivity extends Activity {
    private static final String YTM = "com.google.android.apps.youtube.music";
    private static final long DELAY_MS = 10_000;
    private static final long CHECK_MS = 6_000;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private LinearLayout root;
    private TextView log;
    private EditText search;
    private EditText link;

    private interface Command {
        void run(MediaController controller);
    }

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        int pad = (int) (16 * getResources().getDisplayMetrics().density);
        root.setPadding(pad, pad, pad, pad);

        button("1. Dar permiso", () ->
                startActivity(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)));
        button("2. Ver estado de YouTube Music", this::showStatus);
        button("Pausa / seguir", () -> send("Pausa/seguir", 0, c -> {
            PlaybackState s = c.getPlaybackState();
            if (s != null && s.getState() == PlaybackState.STATE_PLAYING) {
                c.getTransportControls().pause();
            } else {
                c.getTransportControls().play();
            }
        }));
        button("Siguiente", () ->
                send("Siguiente", 0, c -> c.getTransportControls().skipToNext()));

        search = field("Canción a buscar", "La vaca Lola");
        button("3. Prueba A: buscar (en 10 segundos)", () -> {
            String text = search.getText().toString().trim();
            if (text.isEmpty()) {
                write("Escribí una canción primero.");
                return;
            }
            send("Prueba A [" + text + "]", DELAY_MS,
                    c -> c.getTransportControls().playFromSearch(text, new Bundle()));
        });

        link = field("Link de la canción (Compartir > Copiar link)", "");
        button("4. Prueba B: abrir link (en 10 segundos)", () -> {
            String text = link.getText().toString().trim();
            if (!text.startsWith("https://")) {
                write("Pegá primero un link de YouTube Music.");
                return;
            }
            send("Prueba B [" + text + "]", DELAY_MS,
                    c -> c.getTransportControls().playFromUri(Uri.parse(text), new Bundle()));
        });

        button("Copiar resultados", () -> {
            getSystemService(ClipboardManager.class)
                    .setPrimaryClip(ClipData.newPlainText("DJ Auto", log.getText()));
            write("Resultados copiados.");
        });

        log = new TextView(this);
        log.setTextIsSelectable(true);
        root.addView(log);

        ScrollView scroll = new ScrollView(this);
        scroll.addView(root);
        setContentView(scroll);
        write("DJ Auto 0.1, Android " + Build.VERSION.RELEASE + ", "
                + Build.MANUFACTURER + " " + Build.MODEL);
    }

    @Override
    protected void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        super.onDestroy();
    }

    private void button(String text, Runnable action) {
        Button b = new Button(this);
        b.setText(text);
        b.setAllCaps(false);
        b.setOnClickListener(v -> action.run());
        root.addView(b);
    }

    private EditText field(String hint, String value) {
        EditText e = new EditText(this);
        e.setHint(hint);
        e.setText(value);
        e.setSingleLine(true);
        root.addView(e);
        return e;
    }

    /** Returns YouTube Music's media session, or null after logging why there is none. */
    private MediaController findController() {
        try {
            MediaSessionManager manager = getSystemService(MediaSessionManager.class);
            for (MediaController c : manager.getActiveSessions(
                    new ComponentName(this, SessionAccessService.class))) {
                if (YTM.equals(c.getPackageName())) return c;
            }
            write("No encuentro YouTube Music. Poné una canción ahí y volvé a probar.");
        } catch (SecurityException e) {
            write("Falta el permiso: tocá el botón 1.");
        }
        return null;
    }

    private void showStatus() {
        MediaController c = findController();
        if (c == null) return;
        PlaybackState s = c.getPlaybackState();
        long actions = s == null ? 0 : s.getActions();
        write("Suena: " + nowPlaying(c)
                + "\n  Declara buscar: " + yesNo(actions & PlaybackState.ACTION_PLAY_FROM_SEARCH)
                + "\n  Declara abrir link: " + yesNo(actions & PlaybackState.ACTION_PLAY_FROM_URI)
                + "\n  Acciones: " + actions);
    }

    private void send(String name, long delay, Command command) {
        if (findController() == null) return;
        if (delay > 0) write(name + ": abrí Maps ahora, se manda en " + delay / 1000 + " s.");
        handler.postDelayed(() -> {
            // Look the session up again: it may have changed during the delay.
            MediaController c = findController();
            if (c == null) return;
            String before = nowPlaying(c);
            try {
                command.run(c);
            } catch (RuntimeException e) {
                write(name + ": error " + e);
                return;
            }
            write(name + ": orden enviada.");
            handler.postDelayed(() -> {
                MediaController after = findController();
                if (after == null) return;
                write(name + "\n  Antes: " + before + "\n  Después: " + nowPlaying(after));
            }, CHECK_MS);
        }, delay);
    }

    private static String nowPlaying(MediaController c) {
        MediaMetadata m = c.getMetadata();
        PlaybackState s = c.getPlaybackState();
        String song = m == null ? "(sin datos)"
                : m.getString(MediaMetadata.METADATA_KEY_TITLE) + " - "
                + m.getString(MediaMetadata.METADATA_KEY_ARTIST);
        return song + " [estado " + (s == null ? "?" : s.getState()) + "]";
    }

    private static String yesNo(long flag) {
        return flag != 0 ? "sí" : "no";
    }

    private void write(String text) {
        String time = new SimpleDateFormat("HH:mm:ss", Locale.ROOT).format(new Date());
        log.append("\n" + time + " " + text + "\n");
    }
}
