package com.gathin.tvhome;

import android.app.Activity;
import android.app.AlarmManager;
import android.app.Dialog;
import android.app.PendingIntent;
import android.content.ActivityNotFoundException;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.ApplicationInfo;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.RadialGradient;
import android.graphics.Rect;
import android.graphics.Shader;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.TransitionDrawable;
import android.media.tv.TvContract;
import android.media.tv.TvInputInfo;
import android.media.tv.TvInputManager;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.NetworkRequest;
import android.net.Uri;
import android.net.wifi.WifiInfo;
import android.net.wifi.WifiManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.TextPaint;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewTreeObserver;
import android.view.ViewGroup;
import android.view.Window;
import android.view.animation.AnimationUtils;
import android.view.animation.LayoutAnimationController;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.PopupWindow;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.dynamicanimation.animation.DynamicAnimation;
import androidx.dynamicanimation.animation.FloatPropertyCompat;
import androidx.dynamicanimation.animation.SpringAnimation;
import androidx.dynamicanimation.animation.SpringForce;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.File;
import java.io.InputStreamReader;
import java.lang.reflect.Field;
import java.net.HttpURLConnection;
import java.net.URL;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * tvOS style home: black, a pinned dock row, an app grid, and one glass highlight that springs between tiles.
 */
public class MainActivity extends Activity implements AppAdapter.TileListener {

    static int COLUMNS = 4;
    private static final long MINUTE_MS = 60_000L;
    private String liveTvPkg;
    private String liveTvAction;
    private String inputAction;
    private String sourcePanelService;
    private String sourcePanelAction;

    private AppAdapter adapter;
    private RecyclerView grid;
    private FrameLayout root;
    private View gridWrap;
    private GlassView glass;
    private View ambient;
    private Glider glider;
    private boolean gliderOnPill;
    private final int[] pillAt = new int[2], rootAt = new int[2];
    private View topRow, topSettings;
    private final Rect alignCard = new Rect(), alignButton = new Rect();
    private static final float HERO_WIDTH_SHARE = 0.40f;
    private static final float HERO_NAME_WIDTH_SHARE = 0.60f;
    private static final float HERO_TITLE_MAX_SP = 40f;
    private static final float HERO_GAP_DP = 67f;
    private static final float HERO_TITLE_MIN_SP = 26f;
    private int heroMaxWidth, heroNameMaxWidth;
    private View heroShelf;
    private TextView heroName;
    private TextView heroDesc;
    private TextView heroWhere;
    private String placeName;
    private String placeText = "", placeCountry = "";
    private int ambientColor = -1;
    private boolean heroShown;
    private boolean ambientShown;

    private int glowFrom;
    private float glowMix = 1f;
    private android.animation.ValueAnimator glowBlend;
    private Bitmap ambientShape;
    private float heroBottom;
    private View btnInputs;
    private TextView btnWifi;
    private TextView shamsiDate;
    private TextView tvPrayerTime;
    private boolean shamsi;
    private String vpnApp;
    private SpringAnimation springX, springY;
    private float glassTargetX, glassTargetY;
    private float glassScrollShift;
    private boolean glassShown;
    private static int lastFocused = 0;
    private static String lastFocusedKey;
    private float density;
    private boolean moduleCards;
    private boolean reducedMotion;
    private Set<String> hiddenApps = Collections.emptySet();
    private List<Cards.Card> cards = Collections.emptyList();
    private boolean tilesReady;
    private boolean tilesAnimatedOnce;
    private int rowsBelowDockSetting;
    private static final long FIRST_FRAME_WAIT_MS = 1200;
    private static final long RETURN_SETTLE_MS = 6000;
    private boolean resuming;
    private boolean firstFrameHeld;
    private Dialog cardPrompt;
    private boolean promptsPaused;
    private PopupWindow openPopup;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private List<File> wallpapers = Collections.emptyList();
    private long wallpaperIntervalMs;
    private final java.util.concurrent.ExecutorService wallDecoder = java.util.concurrent.Executors.newSingleThreadExecutor();
    private long wallShownAt;
    private ImageView wallView;
    private Bitmap wallBitmap;
    private Config config;
    private boolean placesMode;
    private volatile boolean placesRefreshRunning;

    private final ConnectivityManager.NetworkCallback networkCallback = new ConnectivityManager.NetworkCallback() {
        @Override
        public void onAvailable(@NonNull Network network) {
            handler.post(() -> {
                updateWifiLabel();
                loadJakimPrayerTimes();
            });
        }

        @Override
        public void onLost(@NonNull Network network) {
            handler.post(MainActivity.this::updateWifiLabel);
        }
    };

    private final TvInputManager.TvInputCallback inputCallback = new TvInputManager.TvInputCallback() {
        @Override
        public void onInputAdded(String inputId) {
            updateInputsButton();
        }

        @Override
        public void onInputRemoved(String inputId) {
            updateInputsButton();
        }
    };

    private final ConnectivityManager.NetworkCallback vpnCallback = new ConnectivityManager.NetworkCallback() {
        @Override
        public void onAvailable(@NonNull Network network) {
            handler.post(MainActivity.this::updateWifiLabel);
        }

        @Override
        public void onLost(@NonNull Network network) {
            handler.post(MainActivity.this::updateWifiLabel);
        }
    };

    private final IntentFilter packageFilter = new IntentFilter();
    private final BroadcastReceiver packageReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            if (Intent.ACTION_PACKAGE_REMOVED.equals(intent.getAction())
                    && intent.getBooleanExtra(Intent.EXTRA_REPLACING, false)) return;
            reloadApps(false);
        }
    };

    private final Runnable minuteTick = new Runnable() {
        @Override
        public void run() {
            updateShamsiDate();
            updateWifiLabel();
            refreshPlacesIfDue();
            handler.postDelayed(this, MINUTE_MS);
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);
        density = getResources().getDisplayMetrics().density;
        Config cfg = Config.load(this);
        COLUMNS = cfg.columns;
        reducedMotion = cfg.reducedMotion;
        liveTvPkg = cfg.liveTvPackage;
        liveTvAction = cfg.liveTvAction;
        inputAction = cfg.inputAction;
        sourcePanelService = cfg.sourcePanelService;
        sourcePanelAction = cfg.sourcePanelAction;

        root = findViewById(R.id.root);
        long bootAt = System.currentTimeMillis() - android.os.SystemClock.elapsedRealtime();
        SharedPreferences launch = getSharedPreferences("launch", MODE_PRIVATE);
        if (Math.abs(launch.getLong("boot_at", 0) - bootAt) < 60_000) tilesAnimatedOnce = true;
        else launch.edit().putLong("boot_at", bootAt).apply();
        root.setBackgroundColor(cfg.backgroundColor);
        config = cfg;
        wallpapers = cfg.wallpapers;
        wallpaperIntervalMs = cfg.wallpaperIntervalMs;
        placesMode = cfg.places;
        if (placesMode) wallpapers = PlaceWallpapers.list(this);
        if (!wallpapers.isEmpty()) showNextWallpaper(false);
        else if (cfg.wallpaper != null && !placesMode) setWallpaper(decodeWallpaper(cfg.wallpaper), false);

        glass = findViewById(R.id.glass);
        ambient = findViewById(R.id.ambient);
        Backdrop.setWorker(wallDecoder, handler);
        heroShelf = findViewById(R.id.heroShelf);
        heroName = findViewById(R.id.heroName);
        heroDesc = findViewById(R.id.heroDesc);
        heroWhere = findViewById(R.id.heroWhere);
        int usable = getResources().getDisplayMetrics().widthPixels - (int) ((55 + 56) * density);
        heroMaxWidth = Math.round(usable * HERO_WIDTH_SHARE);
        heroNameMaxWidth = Math.round(usable * HERO_NAME_WIDTH_SHARE);
        heroName.setMaxWidth(heroNameMaxWidth);
        heroDesc.setMaxWidth(heroMaxWidth);
        heroShelf.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, orr, ob) -> {
            if (heroBottom > 0) v.setY(heroBottom - v.getHeight());
        });

        btnWifi = findViewById(R.id.btnWifi);
        if (!cfg.showNetworkPill) btnWifi.setVisibility(View.GONE);
        shamsiDate = findViewById(R.id.shamsiDate);
        tvPrayerTime = findViewById(R.id.tvPrayerTime);
        tvPrayerTime.setOnClickListener(v -> showJakimZoneDialog());
        // Henti manual audio azan dengan tekan lama pada teks waktu solat
        tvPrayerTime.setOnLongClickListener(v -> {
            Intent stopIntent = new Intent(this, AzanService.class);
            stopIntent.setAction(AzanService.ACTION_STOP);
            startService(stopIntent);
            Toast.makeText(this, "Azan dihentikan", Toast.LENGTH_SHORT).show();
            return true;
        });
        loadJakimPrayerTimes();

        shamsi = cfg.shamsiDate;
        if (shamsi) {
            shamsiDate.setVisibility(View.VISIBLE);
            TextView date = findViewById(R.id.date);
            date.setTextSize(11f);
            date.setPadding(0, (int) (4 * density), 0, 0);
        }
        TextView clock = findViewById(R.id.clock), amPm = findViewById(R.id.ampm), dateLine = findViewById(R.id.date);
        View dateBlock = findViewById(R.id.dateBlock);
        dateBlock.setTranslationY(dateLine.getPaint().getFontMetrics().descent - clock.getPaint().getFontMetrics().descent);
        ((View) dateBlock.getParent()).addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            Rect cap = new Rect();
            dateLine.getPaint().getTextBounds("O", 0, 1, cap);
            float capsAtTop = ClockDream.capInset(clock, "0") - ClockDream.capInset(amPm, "AM");
            float foot = amPm.getTop() + capsAtTop + amPm.getBaseline();
            float dateTop = dateBlock.getTop() + dateBlock.getTranslationY() + dateLine.getTop() + dateLine.getBaseline() + cap.top;
            amPm.setTranslationY(Math.round(capsAtTop + (foot + dateTop) / 2f - foot));
        });
        vpnApp = cfg.vpnApp;
        moduleCards = cfg.moduleCards;
        hiddenApps = new HashSet<>(cfg.hiddenApps);

        grid = findViewById(R.id.grid);
        grid.setLayoutManager(new GridLayoutManager(this, COLUMNS) {
            @Override
            public void onLayoutChildren(RecyclerView.Recycler recycler, RecyclerView.State state) {
                parkDock();
                super.onLayoutChildren(recycler, state);
            }
        });
        grid.setHasFixedSize(true);
        grid.setItemAnimator(null);
        DockDecoration tray = new DockDecoration(COLUMNS, density);
        grid.addItemDecoration(tray);
        grid.getViewTreeObserver().addOnGlobalLayoutListener(this::alignTopButtons);
        Backdrop.watch(grid);
        setUpGlider();
        holdFirstFrame();
        for (int i = 0; i < grid.getItemDecorationCount(); i++) {
            if (grid.getItemDecorationAt(i) instanceof DockDecoration) {
                ((DockDecoration) grid.getItemDecorationAt(i)).setGlider(glider);
            }
        }
        glider.addCompanion(grid, tray.area);
        for (int id : new int[]{R.id.btnInputs, R.id.btnWifi, R.id.btnSettings}) {
            View pill = findViewById(id);
            pill.setBackground(new GlassDrawable(pill, 21 * density, density, glider));
            glider.addCompanion(pill);
            Backdrop.watch(pill);
            pill.setOnFocusChangeListener((v, has) -> {
                if (has) moveTopHighlight(v);
            });
        }
        if (!tilesAnimatedOnce) {
            int enterAnim = reducedMotion ? R.anim.tile_enter_reduced : R.anim.tile_enter;
            float enterDelay = reducedMotion ? 0f : 0.06f;
            grid.setLayoutAnimation(new LayoutAnimationController(
                    AnimationUtils.loadAnimation(this, enterAnim), enterDelay));
        }
        adapter = new AppAdapter(this, this, COLUMNS, cfg);
        grid.setAdapter(adapter);

        rowsBelowDockSetting = cfg.rowsBelowDock;
        grid.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            parkDock();
            updateTopFade();
        });

        gridWrap = findViewById(R.id.gridWrap);

        grid.addOnScrollListener(new RecyclerView.OnScrollListener() {
            @Override
            public void onScrolled(@NonNull RecyclerView rv, int dx, int dy) {
                updateTopFade();
                if (!glassShown) return;
                glassTargetY -= dy;
                glassScrollShift -= dy;
                glider.scrolled(dy);
            }
        });

        springX = new SpringAnimation(glass, DynamicAnimation.TRANSLATION_X);
        springY = new SpringAnimation(glass, new FloatPropertyCompat<View>("glassContentY") {
            @Override
            public float getValue(View v) {
                return v.getTranslationY() - glassScrollShift;
            }

            @Override
            public void setValue(View v, float value) {
                v.setTranslationY(value + glassScrollShift);
            }
        });
        for (SpringAnimation s : new SpringAnimation[]{springX, springY}) {
            if (reducedMotion) {
                s.setSpring(new SpringForce().setStiffness(1400f).setDampingRatio(0.95f));
                s.setMinimumVisibleChange(1.5f);
            } else {
                s.setSpring(new SpringForce().setStiffness(900f).setDampingRatio(1.0f));
            }
        }

        btnInputs = findViewById(R.id.btnInputs);
        View btnSettings = findViewById(R.id.btnSettings);
        btnInputs.setOnClickListener(v -> showInputs());
        btnWifi.setOnClickListener(v -> openNetworkPill());
        btnWifi.setOnLongClickListener(v -> {
            open(systemIntent(Settings.ACTION_WIFI_SETTINGS));
            return true;
        });
        btnSettings.setOnClickListener(v -> open(systemIntent(Settings.ACTION_SETTINGS)));
        btnSettings.setOnLongClickListener(v -> {
            if (!moduleCards) return false;
            showModuleCards();
            return true;
        });

        View.OnKeyListener pillKeys = (v, keyCode, event) -> {
            if (event.getAction() != KeyEvent.ACTION_DOWN) return false;
            if (keyCode == KeyEvent.KEYCODE_DPAD_UP) return true;
            if (keyCode == KeyEvent.KEYCODE_DPAD_DOWN) {
                focusTile(lastFocused % COLUMNS);
                return true;
            }
            if (keyCode == KeyEvent.KEYCODE_DPAD_LEFT) {
                return v.getId() == R.id.btnInputs
                        || (v.getId() == R.id.btnWifi && btnInputs.getVisibility() != View.VISIBLE)
                        || (v.getId() == R.id.btnSettings && btnInputs.getVisibility() != View.VISIBLE
                            && btnWifi.getVisibility() != View.VISIBLE);
            }
            return keyCode == KeyEvent.KEYCODE_DPAD_RIGHT && v.getId() == R.id.btnSettings;
        };
        btnInputs.setOnKeyListener(pillKeys);
        btnWifi.setOnKeyListener(pillKeys);
        btnSettings.setOnKeyListener(pillKeys);

        getWindow().getDecorView().getViewTreeObserver().addOnGlobalFocusChangeListener((oldF, newF) -> {
            boolean onTile = newF != null && newF.getId() == R.id.card;
            if (!onTile) hideGlass();
            if (!onTile && (newF == null || !(isTopPill(newF) || inMenu(newF)))) glider.hide();
        });

        packageFilter.addAction(Intent.ACTION_PACKAGE_ADDED);
        packageFilter.addAction(Intent.ACTION_PACKAGE_REMOVED);
        packageFilter.addAction(Intent.ACTION_PACKAGE_CHANGED);
        packageFilter.addDataScheme("package");

        ConnectivityManager cm = getSystemService(ConnectivityManager.class);
        TvInputManager tim = (TvInputManager) getSystemService(TV_INPUT_SERVICE);
        if (tim != null) tim.registerCallback(inputCallback, handler);
        if (cm != null) {
            cm.registerDefaultNetworkCallback(networkCallback);
            cm.registerNetworkCallback(new NetworkRequest.Builder()
                    .addTransportType(NetworkCapabilities.TRANSPORT_VPN)
                    .removeCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)
                    .build(), vpnCallback);
        }
    }

    private void loadJakimPrayerTimes() {
        if (tvPrayerTime == null) return;
        SharedPreferences prefs = getSharedPreferences("jakim_prefs", MODE_PRIVATE);
        final String zone = prefs.getString("zone_code", "SGR01");
        final String apiUrl = "https://www.e-solat.gov.my/index.php?r=esolatApi/takwimsolat&period=today&zone=" + zone;

        wallDecoder.execute(() -> {
            HttpURLConnection conn = null;
            try {
                URL url = new URL(apiUrl);
                conn = (HttpURLConnection) url.openConnection();
                conn.setRequestMethod("GET");
                conn.setConnectTimeout(10000);
                conn.setReadTimeout(10000);

                BufferedReader reader = new BufferedReader(new InputStreamReader(conn.getInputStream()));
                StringBuilder sb = new StringBuilder();
                String line;
                while ((line = reader.readLine()) != null) {
                    sb.append(line);
                }
                reader.close();

                JSONObject json = new JSONObject(sb.toString());
                JSONObject today = json.getJSONArray("prayerTime").getJSONObject(0);

                final String fajrRaw = today.getString("fajr");
                final String dhuhrRaw = today.getString("dhuhr");
                final String asrRaw = today.getString("asr");
                final String maghribRaw = today.getString("maghrib");
                final String ishaRaw = today.getString("isha");

                String subuh = formatPrayerTime(fajrRaw);
                String zohor = formatPrayerTime(dhuhrRaw);
                String asar = formatPrayerTime(asrRaw);
                String maghrib = formatPrayerTime(maghribRaw);
                String isyak = formatPrayerTime(ishaRaw);

                final String display = "Subuh " + subuh + "  •  Zohor " + zohor + "  •  Asar " + asar
                        + "  •  Maghrib " + maghrib + "  •  Isyak " + isyak;

                handler.post(() -> {
                    if (!isDestroyed() && tvPrayerTime != null) {
                        tvPrayerTime.setText(display);
                        if (isShowSolatEnabled()) {
                            scheduleAzanAlarm("Subuh", fajrRaw, 101);
                            scheduleAzanAlarm("Zohor", dhuhrRaw, 102);
                            scheduleAzanAlarm("Asar", asrRaw, 103);
                            scheduleAzanAlarm("Maghrib", maghribRaw, 104);
                            scheduleAzanAlarm("Isyak", ishaRaw, 105);
                        }
                    }
                });
            } catch (Exception e) {
                handler.post(() -> {
                    if (!isDestroyed() && tvPrayerTime != null && tvPrayerTime.getText().toString().startsWith("Memuatkan")) {
                        tvPrayerTime.setText("Waktu Solat JAKIM (" + zone + ") tidak tersedia");
                    }
                });
            } finally {
                if (conn != null) conn.disconnect();
            }
        });
    }

    private boolean isShowSolatEnabled() {
        try {
            Field f = BuildConfig.class.getField("SHOW_SOLAT");
            return f.getBoolean(null);
        } catch (Exception ignored) {
            return true;
        }
    }

    private void scheduleAzanAlarm(String prayerName, String time24h, int requestCode) {
        try {
            String[] parts = time24h.split(":");
            if (parts.length < 2) return;
            int hour = Integer.parseInt(parts[0].trim());
            int minute = Integer.parseInt(parts[1].trim());
            int second = parts.length >= 3 ? Integer.parseInt(parts[2].trim()) : 0;

            Calendar cal = Calendar.getInstance();
            cal.set(Calendar.HOUR_OF_DAY, hour);
            cal.set(Calendar.MINUTE, minute);
            cal.set(Calendar.SECOND, second);
            cal.set(Calendar.MILLISECOND, 0);

            if (cal.getTimeInMillis() <= System.currentTimeMillis()) return;

            Intent intent = new Intent(this, AzanReceiver.class);
            intent.putExtra(AzanService.EXTRA_PRAYER_NAME, prayerName);

            int flags = PendingIntent.FLAG_UPDATE_CURRENT;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                flags |= PendingIntent.FLAG_IMMUTABLE;
            }
            PendingIntent pi = PendingIntent.getBroadcast(this, requestCode, intent, flags);

            AlarmManager am = (AlarmManager) getSystemService(ALARM_SERVICE);
            if (am == null) return;

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, cal.getTimeInMillis(), pi);
            } else {
                am.setExact(AlarmManager.RTC_WAKEUP, cal.getTimeInMillis(), pi);
            }
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    private String formatPrayerTime(String raw24h) {
        try {
            SimpleDateFormat inFmt = new SimpleDateFormat("HH:mm:ss", Locale.US);
            SimpleDateFormat outFmt = new SimpleDateFormat("h:mm a", Locale.US);
            Date d = inFmt.parse(raw24h);
            return d != null ? outFmt.format(d) : raw24h.substring(0, 5);
        } catch (Exception e) {
            return raw24h.length() >= 5 ? raw24h.substring(0, 5) : raw24h;
        }
    }

    private void showJakimZoneDialog() {
        final String[] labels = {
                "JHR02 — Johor Bahru, Kota Tinggi, Mersing, Kulai",
                "KDH01 — Kota Setar, Kubang Pasu, Pokok Sena",
                "KTN01 — Kota Bharu, Bachok, Pasir Puteh, Tumpat",
                "MLK01 — Seluruh Negeri Melaka",
                "NGS02 — Seremban, Port Dickson, Rembau, Nilai",
                "PHG02 — Kuantan, Pekan, Rompin, Muadzam Shah",
                "PNG01 — Seluruh Negeri Pulau Pinang",
                "PRK01 — Tapah, Slim River, Tanjung Malim",
                "PRK02 — Ipoh, Batu Gajah, Kampar, Tg. Rambutan",
                "SBH07 — Kota Kinabalu, Ranau, Tuaran, Papar",
                "SGR01 — Kajang, Hulu Langat, Gombak, Petaling, Sepang",
                "SGR02 — Kuala Selangor, Sabak Bernam",
                "SGR03 — Klang, Kuala Langat",
                "SWK08 — Kuching, Bau, Lundu, Samarahan",
                "TRG01 — Kuala Terengganu, Marang, Kuala Nerus",
                "WLY01 — Kuala Lumpur, Putrajaya"
        };
        final String[] codes = {
                "JHR02", "KDH01", "KTN01", "MLK01",
                "NGS02", "PHG02", "PNG01", "PRK01",
                "PRK02", "SBH07", "SGR01", "SGR02",
                "SGR03", "SWK08", "TRG01", "WLY01"
        };

        SharedPreferences prefs = getSharedPreferences("jakim_prefs", MODE_PRIVATE);
        String current = prefs.getString("zone_code", "SGR01");
        int checked = 0;
        for (int i = 0; i < codes.length; i++) {
            if (codes[i].equals(current)) {
                checked = i;
                break;
            }
        }

        new android.app.AlertDialog.Builder(this)
                .setTitle("Pilih Zon Waktu Solat JAKIM")
                .setSingleChoiceItems(labels, checked, (dialog, which) -> {
                    prefs.edit().putString("zone_code", codes[which]).apply();
                    tvPrayerTime.setText("Memuatkan waktu solat (" + codes[which] + ")...");
                    loadJakimPrayerTimes();
                    dialog.dismiss();
                })
                .setNegativeButton("Tutup", null)
                .show();
    }

    private Bitmap decodeWallpaper(File file) {
        try {
            android.util.DisplayMetrics dm = getResources().getDisplayMetrics();
            android.graphics.BitmapFactory.Options opts = new android.graphics.BitmapFactory.Options();
            opts.inJustDecodeBounds = true;
            android.graphics.BitmapFactory.decodeFile(file.getPath(), opts);
            int sample = 1;
            while (opts.outWidth / (sample * 2) >= dm.widthPixels && opts.outHeight / (sample * 2) >= dm.heightPixels) sample *= 2;
            opts.inJustDecodeBounds = false;
            opts.inSampleSize = sample;
            opts.inPreferredConfig = Bitmap.Config.RGB_565;
            return android.graphics.BitmapFactory.decodeFile(file.getPath(), opts);
        } catch (Exception | OutOfMemoryError e) {
            return null;
        }
    }

    private void setWallpaper(Bitmap bmp, boolean fade) {
        setWallpaper(bmp, fade, null);
    }

    private void setWallpaper(Bitmap bmp, boolean fade, Bitmap blur) {
        if (bmp == null) return;
        if (wallView == null) {
            wallView = new ImageView(this);
            wallView.setScaleType(ImageView.ScaleType.CENTER_CROP);
            if (placesMode) wallView.setColorFilter(0xFF7A7A7A, PorterDuff.Mode.MULTIPLY);
            root.addView(wallView, 0, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        }
        Bitmap old = wallBitmap;
        wallBitmap = bmp;
        if (fade && old != null && !reducedMotion) {
            TransitionDrawable t = new TransitionDrawable(new android.graphics.drawable.Drawable[]{
                    new BitmapDrawable(getResources(), old),
                    new BitmapDrawable(getResources(), bmp)
            });
            wallView.setImageDrawable(t);
            t.startTransition(400);
        } else {
            wallView.setImageBitmap(bmp);
        }
    }
    // Kekalkan kaedah sedia ada anda di bawah ini (showNextWallpaper, alignTopButtons, setUpGlider, dll.)
}
