package com.djauto.prueba;

import android.Manifest;
import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.AlertDialog;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothManager;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.Gravity;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.WriterException;
import com.google.zxing.common.BitMatrix;
import com.google.zxing.qrcode.QRCodeWriter;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.net.SocketException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class MainActivity extends Activity {
    private final ExecutorService network = Executors.newSingleThreadExecutor();
    private final Handler main = new Handler(Looper.getMainLooper());
    private Store store;
    private LinearLayout root;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        store = new Store(this);
        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        int pad = dp(16);
        root.setPadding(pad, pad, pad, pad);
        ScrollView scroll = new ScrollView(this);
        scroll.addView(root);
        setContentView(scroll);
        if (state == null) receive(getIntent());
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        receive(intent);
    }

    @Override
    protected void onResume() {
        super.onResume();
        render();
    }

    @Override
    protected void onDestroy() {
        network.shutdown();
        super.onDestroy();
    }

    private void receive(Intent intent) {
        if (!Intent.ACTION_SEND.equals(intent.getAction())) return;
        String text = intent.getStringExtra(Intent.EXTRA_TEXT);
        if (text != null) addList(text);
    }

    private void render() {
        root.removeAllViews();
        if (!hasAccess()) {
            text("Falta un permiso para poder controlar YouTube Music.", 18);
            button("Dar permiso", () ->
                    startActivity(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)));
            return;
        }

        if (!Settings.canDrawOverlays(this)) {
            text("Falta permitir que DJ Auto se muestre sobre otras apps. Sin eso, Android deja "
                    + "muda la música después de una pausa.", 18);
            button("Permitir", () -> startActivity(new Intent(
                    Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:" + getPackageName()))));
            return;
        }

        boolean on = RemoteService.serving();
        button(on ? "Apagar control remoto" : "Encender control remoto", () -> {
            Intent service = new Intent(this, RemoteService.class);
            if (on) stopService(service);
            else startForegroundService(service);
            main.postDelayed(() -> {
                if (!isDestroyed()) render();
            }, 500);
        });
        if (on) renderConnection();

        button("Abrir YouTube Music", () -> {
            try {
                startActivity(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
                        .setPackage(SessionAccessService.YTM)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            } catch (ActivityNotFoundException e) {
                toast("YouTube Music no está instalado");
            }
        });

        String car = store.carName();
        button(car == null ? "Encender solo al conectarse al auto"
                : "Se enciende con: " + car + " (cambiar)", this::chooseCar);

        text("Listas", 20);
        JSONArray lists = store.lists();
        for (int i = 0; i < lists.length(); i++) {
            JSONObject list = lists.optJSONObject(i);
            String name = list.optString("name");
            button("Quitar " + name + " (" + list.optJSONArray("songs").length() + ")", () -> {
                store.remove(list.optString("id"));
                render();
            });
        }
        if (lists.length() > 0) button("Actualizar listas", this::refresh);

        EditText link = new EditText(this);
        link.setHint("Link de una lista de YouTube Music");
        link.setSingleLine(true);
        root.addView(link);
        button("Agregar lista", () -> addList(link.getText().toString()));
    }

    private void renderConnection() {
        List<String> addresses = localAddresses();
        if (addresses.isEmpty()) {
            text("Activá \"Compartir internet\" (hotspot) y volvé a esta pantalla.", 16);
            return;
        }
        text("Conectá el otro teléfono al hotspot de este y escaneá el código con su cámara.", 16);
        for (String address : addresses) {
            String url = "http://" + address + ":" + RemoteServer.PORT + "/";
            ImageView qr = new ImageView(this);
            qr.setImageBitmap(qr(url + "#" + store.code()));
            qr.setContentDescription("Código QR para " + url);
            root.addView(qr, new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, dp(240)));
            text(url, 16);
        }
        text("Código: " + store.code(), 16);
    }

    private void chooseCar() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
                && checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT)
                != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.BLUETOOTH_CONNECT}, 1);
            return;
        }
        showPairedDevices();
    }

    @Override
    public void onRequestPermissionsResult(int request, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(request, permissions, results);
        if (results.length > 0 && results[0] == PackageManager.PERMISSION_GRANTED) {
            showPairedDevices();
        } else {
            toast("Sin ese permiso no puedo detectar el auto");
        }
    }

    @SuppressLint("MissingPermission") // Both callers check it first.
    private void showPairedDevices() {
        BluetoothManager manager = getSystemService(BluetoothManager.class);
        if (manager == null || manager.getAdapter() == null || !manager.getAdapter().isEnabled()) {
            toast("Prendé el Bluetooth y probá de nuevo");
            return;
        }
        List<BluetoothDevice> devices = new ArrayList<>(manager.getAdapter().getBondedDevices());
        String[] names = new String[devices.size()];
        for (int i = 0; i < names.length; i++) {
            String name = devices.get(i).getName();
            names[i] = name == null ? devices.get(i).getAddress() : name;
        }
        new AlertDialog.Builder(this)
                .setTitle("¿Cuál es tu auto?")
                .setItems(names, (dialog, i) -> {
                    store.setCar(devices.get(i).getAddress(), names[i]);
                    render();
                })
                .setNeutralButton("Ninguno", (dialog, i) -> {
                    store.setCar(null, null);
                    render();
                })
                .show();
    }

    private boolean hasAccess() {
        try {
            SessionAccessService.youTubeMusic(this);
            return true;
        } catch (SecurityException e) {
            return false;
        }
    }

    private void addList(String text) {
        String id = Playlists.idFrom(text);
        if (id == null) {
            toast("Ese link no es de una lista");
            return;
        }
        toast("Cargando lista...");
        load(Collections.singletonList(id));
    }

    private void refresh() {
        List<String> ids = new ArrayList<>();
        JSONArray lists = store.lists();
        for (int i = 0; i < lists.length(); i++) ids.add(lists.optJSONObject(i).optString("id"));
        toast("Actualizando...");
        load(ids);
    }

    private void load(List<String> ids) {
        network.execute(() -> {
            int failed = 0;
            for (String id : ids) {
                try {
                    store.put(Playlists.fetch(id));
                } catch (IOException | JSONException | RuntimeException e) {
                    failed++;
                }
            }
            int errors = failed;
            main.post(() -> {
                if (isDestroyed()) return;
                toast(errors == 0 ? "Listo" : "No pude leer " + errors
                        + " lista(s). Revisá la conexión y que no sean privadas.");
                render();
            });
        });
    }

    /** Private IPv4 addresses, hotspot or Wi-Fi; mobile data and VPN interfaces are skipped. */
    private static List<String> localAddresses() {
        List<String> found = new ArrayList<>();
        try {
            for (NetworkInterface n : Collections.list(NetworkInterface.getNetworkInterfaces())) {
                if (!n.isUp() || !n.getName().matches("(wlan|ap|swlan|softap|wifi).*")) continue;
                for (InetAddress a : Collections.list(n.getInetAddresses())) {
                    if (a instanceof Inet4Address && a.isSiteLocalAddress()) {
                        found.add(a.getHostAddress());
                    }
                }
            }
        } catch (SocketException e) {
            return found;
        }
        return found;
    }

    private static Bitmap qr(String content) {
        int size = 480;
        Bitmap bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.RGB_565);
        try {
            BitMatrix bits = new QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, size, size);
            for (int y = 0; y < size; y++) {
                for (int x = 0; x < size; x++) {
                    bitmap.setPixel(x, y, bits.get(x, y) ? Color.BLACK : Color.WHITE);
                }
            }
        } catch (WriterException e) {
            throw new IllegalStateException(e);
        }
        return bitmap;
    }

    private void text(String value, int size) {
        TextView view = new TextView(this);
        view.setText(value);
        view.setTextSize(size);
        view.setGravity(Gravity.CENTER_HORIZONTAL);
        view.setPadding(0, dp(8), 0, dp(8));
        root.addView(view);
    }

    private void button(String label, Runnable action) {
        Button b = new Button(this);
        b.setText(label);
        b.setAllCaps(false);
        b.setOnClickListener(v -> action.run());
        root.addView(b);
    }

    private void toast(String message) {
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show();
    }

    private int dp(int value) {
        return (int) (value * getResources().getDisplayMetrics().density);
    }
}
