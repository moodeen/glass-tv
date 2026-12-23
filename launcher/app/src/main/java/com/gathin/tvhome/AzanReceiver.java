package com.gathin.tvhome;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;

import androidx.core.content.ContextCompat;

public class AzanReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        String prayerName = intent.getStringExtra(AzanService.EXTRA_PRAYER_NAME);
        if (prayerName == null) prayerName = "Solat";

        SharedPreferences prefs = context.getSharedPreferences("jakim_prefs", Context.MODE_PRIVATE);
        String zone = prefs.getString("zone_code", "SGR01");

        Intent svc = new Intent(context, AzanService.class);
        svc.setAction(AzanService.ACTION_START);
        svc.putExtra(AzanService.EXTRA_PRAYER_NAME, prayerName);
        svc.putExtra(AzanService.EXTRA_ZONE_CODE, zone);

        ContextCompat.startForegroundService(context, svc);
    }
}
