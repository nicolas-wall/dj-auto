package com.djauto.prueba;

import android.bluetooth.BluetoothDevice;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.util.Log;

/** Turns the remote on and off when the chosen car connects and disconnects. */
public class CarReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        BluetoothDevice device = intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE);
        if (device == null || !device.getAddress().equals(new Store(context).carAddress())) return;
        Intent service = new Intent(context, RemoteService.class);
        if (BluetoothDevice.ACTION_ACL_CONNECTED.equals(intent.getAction())) {
            try {
                context.startForegroundService(service);
            } catch (IllegalStateException e) {
                Log.e("DJAuto", "Android did not allow starting the remote", e);
            }
        } else if (BluetoothDevice.ACTION_ACL_DISCONNECTED.equals(intent.getAction())) {
            context.stopService(service);
        }
    }
}
