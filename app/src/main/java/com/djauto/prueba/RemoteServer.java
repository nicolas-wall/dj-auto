package com.djauto.prueba;

import android.content.Context;
import android.media.AudioManager;
import android.media.MediaMetadata;
import android.media.session.MediaController;
import android.media.session.MediaSessionManager;
import android.media.session.PlaybackState;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.SystemClock;
import android.util.Log;
import android.view.KeyEvent;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;

/** Tiny HTTP server for the remote page. Only local addresses, and every API call needs the code. */
final class RemoteServer {
    static final int PORT = 8080;
    private static final int MAX_HEADER = 16_384;

    private final Context context;
    private final Store store;
    private final ExecutorService pool = Executors.newFixedThreadPool(8);
    private volatile ServerSocket socket;

    RemoteServer(Context context) {
        this.context = context;
        this.store = new Store(context);
    }

    void start() {
        try {
            ServerSocket s = new ServerSocket();
            s.setReuseAddress(true);
            s.bind(new InetSocketAddress(PORT));
            socket = s;
            new Thread(() -> accept(s), "djauto-server").start();
        } catch (IOException e) {
            Log.e("DJAuto", "Cannot open port " + PORT, e);
        }
    }

    boolean running() {
        ServerSocket s = socket;
        return s != null && !s.isClosed();
    }

    void stop() {
        try {
            if (socket != null) socket.close();
        } catch (IOException ignored) {
            // Nothing left to close.
        }
        pool.shutdownNow();
    }

    private void accept(ServerSocket s) {
        while (!s.isClosed()) {
            try {
                Socket client = s.accept();
                pool.execute(() -> handle(client));
            } catch (IOException | RejectedExecutionException e) {
                if (!s.isClosed()) Log.w("DJAuto", "accept", e);
            }
        }
    }

    private void handle(Socket client) {
        try (Socket c = client) {
            c.setSoTimeout(5_000);
            InetAddress from = c.getInetAddress();
            if (!from.isSiteLocalAddress() && !from.isLoopbackAddress()) return;

            String[] lines = readHeader(c.getInputStream()).split("\r\n");
            String[] request = lines[0].split(" ");
            if (request.length < 2) return;
            String code = "";
            for (String line : lines) {
                if (line.toLowerCase(Locale.ROOT).startsWith("x-code:")) code = line.substring(7).trim();
            }
            respond(c.getOutputStream(), request[0], Uri.parse(request[1]), code);
        } catch (IOException | RuntimeException e) {
            Log.w("DJAuto", "request", e);
        }
    }

    private static String readHeader(InputStream raw) throws IOException {
        InputStream in = new BufferedInputStream(raw);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        int tail = 0;
        for (int b; out.size() < MAX_HEADER && (b = in.read()) >= 0; ) {
            out.write(b);
            tail = (tail << 8) | b;
            if (tail == 0x0D0A0D0A) return new String(out.toByteArray(), StandardCharsets.UTF_8);
        }
        throw new IOException("bad request");
    }

    private void respond(OutputStream out, String method, Uri uri, String code) throws IOException {
        String path = uri.getPath() == null ? "" : uri.getPath();
        if (method.equals("GET") && path.equals("/")) {
            try (InputStream page = context.getAssets().open("remote.html")) {
                ByteArrayOutputStream body = new ByteArrayOutputStream();
                byte[] buffer = new byte[8_192];
                for (int n; (n = page.read(buffer)) > 0; ) body.write(buffer, 0, n);
                send(out, "200 OK", "text/html", body.toByteArray());
            }
            return;
        }
        if (!path.startsWith("/api/")) {
            send(out, "404 Not Found", "text/plain", new byte[0]);
            return;
        }
        if (!code.equals(store.code())) {
            synchronized (this) { // One wrong guess at a time, one per second.
                try {
                    Thread.sleep(1_000);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            }
            send(out, "401 Unauthorized", "application/json", "{}".getBytes(StandardCharsets.UTF_8));
            return;
        }
        String body;
        try {
            if (method.equals("GET") && path.equals("/api/lists")) body = store.lists().toString();
            else if (method.equals("GET") && path.equals("/api/state")) body = state().toString();
            else if (method.equals("POST")) body = command(path, uri).toString();
            else body = error("Pedido desconocido").toString();
        } catch (JSONException e) {
            throw new IOException(e);
        }
        send(out, "200 OK", "application/json", body.getBytes(StandardCharsets.UTF_8));
    }

    private JSONObject state() throws JSONException {
        MediaController c = controller();
        if (c == null) return closed();
        MediaMetadata m = c.getMetadata();
        return new JSONObject()
                .put("title", m == null ? "" : text(m, MediaMetadata.METADATA_KEY_TITLE))
                .put("artist", m == null ? "" : text(m, MediaMetadata.METADATA_KEY_ARTIST))
                .put("playing", playing(c));
    }

    private synchronized JSONObject command(String path, Uri uri) throws JSONException {
        MediaController c = controller();
        if (c == null) return closed();
        MediaController.TransportControls t = c.getTransportControls();
        switch (path) {
            case "/api/play":
                String list = uri.getQueryParameter("list");
                String video = uri.getQueryParameter("v");
                if (!store.contains(list, video)) return error("Esa canción no está en las listas");
                resume(c);
                t.playFromUri(Uri.parse("https://music.youtube.com/watch?v=" + video
                        + "&list=" + list), new Bundle());
                break;
            case "/api/toggle":
                if (playing(c)) t.pause();
                else resume(c);
                break;
            case "/api/next":
                resume(c);
                t.skipToNext();
                break;
            case "/api/prev":
                resume(c);
                t.skipToPrevious();
                break;
            default:
                return error("Pedido desconocido");
        }
        return new JSONObject().put("ok", true);
    }

    /**
     * Resumes paused music before any other command. Since Android 17, playback that starts in
     * the background is silenced unless it comes from a media key, so play() is not enough.
     */
    private void resume(MediaController c) {
        if (playing(c)) return;
        if (mediaKeysGoToYouTubeMusic()) {
            AudioManager audio = context.getSystemService(AudioManager.class);
            long now = SystemClock.uptimeMillis();
            audio.dispatchMediaKeyEvent(new KeyEvent(
                    now, now, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_MEDIA_PLAY, 0));
            audio.dispatchMediaKeyEvent(new KeyEvent(
                    now, now, KeyEvent.ACTION_UP, KeyEvent.KEYCODE_MEDIA_PLAY, 0));
            Log.i("DJAuto", "resume: media key");
        } else {
            Log.i("DJAuto", "resume: play()");
            c.getTransportControls().play();
        }
        try {
            for (int i = 0; i < 25 && !playing(c); i++) Thread.sleep(100);
            Thread.sleep(300);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    /** Media keys go to the last app that played audio, which may not be YouTube Music. */
    private boolean mediaKeysGoToYouTubeMusic() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return false;
        MediaSessionManager manager = context.getSystemService(MediaSessionManager.class);
        return SessionAccessService.YTM.equals(manager.getMediaKeyEventSessionPackageName());
    }

    private static boolean playing(MediaController c) {
        PlaybackState s = c.getPlaybackState();
        return s != null && s.getState() == PlaybackState.STATE_PLAYING;
    }

    private MediaController controller() {
        try {
            return SessionAccessService.youTubeMusic(context);
        } catch (SecurityException e) {
            return null;
        }
    }

    private static JSONObject closed() throws JSONException {
        return error("Abrí YouTube Music en el teléfono del auto");
    }

    private static JSONObject error(String message) throws JSONException {
        return new JSONObject().put("error", message);
    }

    private static String text(MediaMetadata m, String key) {
        String value = m.getString(key);
        return value == null ? "" : value;
    }

    private static void send(OutputStream out, String status, String type, byte[] body)
            throws IOException {
        out.write(("HTTP/1.1 " + status + "\r\nContent-Type: " + type + "; charset=utf-8"
                + "\r\nContent-Length: " + body.length
                + "\r\nCache-Control: no-store\r\nX-Frame-Options: DENY"
                + "\r\nReferrer-Policy: no-referrer\r\nConnection: close\r\n\r\n")
                .getBytes(StandardCharsets.US_ASCII));
        out.write(body);
        out.flush();
    }
}
