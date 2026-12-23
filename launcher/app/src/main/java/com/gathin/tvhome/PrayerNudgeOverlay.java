package com.gathin.tvhome;

import android.content.Context;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.Gravity;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.TextView;

public class PrayerNudgeOverlay {
    public static void show(Context context, String prayerName, String zoneCode) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && !Settings.canDrawOverlays(context)) {
            return;
        }

        Handler main = new Handler(Looper.getMainLooper());
        main.post(() -> {
            try {
                WindowManager wm = (WindowManager) context.getSystemService(Context.WINDOW_SERVICE);
                if (wm == null) return;

                LinearLayout card = new LinearLayout(context);
                card.setOrientation(LinearLayout.VERTICAL);
                int padH = dp(context, 16);
                int padV = dp(context, 12);
                card.setPadding(padH, padV, padH, padV);

                GradientDrawable bg = new GradientDrawable();
                bg.setColor(Color.parseColor("#E6141923"));
                bg.setCornerRadius(dp(context, 12));
                bg.setStroke(dp(context, 1), Color.parseColor("#40FFFFFF"));
                card.setBackground(bg);

                TextView title = new TextView(context);
                title.setText("Waktu " + prayerName);
                title.setTextColor(Color.WHITE);
                title.setTextSize(15f);

                TextView sub = new TextView(context);
                sub.setText("JAKIM • " + zoneCode);
                sub.setTextColor(Color.parseColor("#B8FFFFFF"));
                sub.setTextSize(12f);

                card.addView(title);
                card.addView(sub);

                int type = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                        ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                        : WindowManager.LayoutParams.TYPE_PHONE;

                WindowManager.LayoutParams params = new WindowManager.LayoutParams(
                        WindowManager.LayoutParams.WRAP_CONTENT,
                        WindowManager.LayoutParams.WRAP_CONTENT,
                        type,
                        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                                | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                                | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                        PixelFormat.TRANSLUCENT
                );
                params.gravity = Gravity.TOP | Gravity.END;
                params.x = dp(context, 24);
                params.y = dp(context, 24);

                wm.addView(card, params);

                main.postDelayed(() -> {
                    try {
                        if (card.getWindowToken() != null) {
                            wm.removeView(card);
                        }
                    } catch (Exception ignored) {}
                }, 10_000L);
            } catch (Exception ignored) {
            }
        });
    }

    private static int dp(Context c, int v) {
        return Math.round(v * c.getResources().getDisplayMetrics().density);
    }
}
