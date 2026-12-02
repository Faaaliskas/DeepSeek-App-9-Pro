package com.falisk.deepseekcompanion;

import android.animation.ArgbEvaluator;
import android.animation.ValueAnimator;
import android.app.Activity;
import android.view.animation.AccelerateDecelerateInterpolator;
import android.app.Dialog;
import android.content.BroadcastReceiver;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.graphics.drawable.RippleDrawable;
import android.view.MotionEvent;
import android.view.animation.OvershootInterpolator;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.PowerManager;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import com.falisk.deepseekcompanion.ui.Material3SwitchView;
import com.falisk.deepseekcompanion.ui.SyncButtonView;
import com.falisk.deepseekcompanion.ui.ThreeDotsButtonView;

public class MainActivity extends Activity {
    private static final String PREFS = "deepseek_companion_prefs";

    private ScrollView rootScroll;
    private LinearLayout cardService, cardLsposed, cardChats;
    private TextView tvTitle, tvSubtitle;
    private TextView lblServiceSection, tvServiceTitle, tvServiceStatus, tvBatteryHint;
    private TextView lblLsposedSection, tvLsposedStatus, tvLsposedDetail;
    private TextView lblChatsSection, tvChatsSummary;
    private Button btnBattery, btnOpenDeepSeek, btnRefreshChats;
    private Material3SwitchView switchService;
    private SyncButtonView btnSync;
    private ThreeDotsButtonView btnMenu;

    private int bgColor, cardColor, accentColor, onAccentColor, tonalColor, onTonalColor;
    private int primaryTextColor, secondaryTextColor, okGreenColor, warnRedColor;
    private boolean isDark;

    private final BroadcastReceiver uiReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            refreshUi();
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);
        bindViews();
        applyAdaptiveMaterialYouTheme();
        if (Build.VERSION.SDK_INT >= 31) {
            if (checkSelfPermission("android.permission.BLUETOOTH_CONNECT") != android.content.pm.PackageManager.PERMISSION_GRANTED) {
                requestPermissions(new String[]{"android.permission.BLUETOOTH_CONNECT"}, 101);
            }
        }
        DeepSeekRepository.get(this).detectWatchModel(this);
        KeepAliveService.start(this);
        refreshUi();
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        DeepSeekRepository.get(this).detectWatchModel(this);
        refreshUi();
    }

    @Override
    protected void onResume() {
        super.onResume();
        IntentFilter f = new IntentFilter(HookReceiver.ACTION_STATE_CHANGED);
        try {
            if (Build.VERSION.SDK_INT >= 33) {
                Context.class.getMethod("registerReceiver", BroadcastReceiver.class, IntentFilter.class, int.class)
                        .invoke(this, uiReceiver, f, 4);
            } else {
                registerReceiver(uiReceiver, f);
            }
        } catch (Throwable t) {
            try { registerReceiver(uiReceiver, f); } catch (Throwable ignored) {}
        }
        refreshUi();
    }

    @Override
    protected void onPause() {
        super.onPause();
        try { unregisterReceiver(uiReceiver); } catch (Throwable ignored) {}
    }

    private void bindViews() {
        rootScroll = findViewById(R.id.root_scroll);
        cardService = findViewById(R.id.card_service);
        cardLsposed = findViewById(R.id.card_lsposed);
        cardChats = findViewById(R.id.card_chats);
        tvTitle = findViewById(R.id.tv_title);
        tvSubtitle = findViewById(R.id.tv_subtitle);

        lblServiceSection = findViewById(R.id.lbl_service_section);
        tvServiceTitle = findViewById(R.id.tv_service_title);
        tvServiceStatus = findViewById(R.id.tv_service_status);
        tvBatteryHint = findViewById(R.id.tv_battery_hint);
        btnBattery = findViewById(R.id.btn_battery_settings);
        switchService = findViewById(R.id.switch_service);

        lblLsposedSection = findViewById(R.id.lbl_lsposed_section);
        tvLsposedStatus = findViewById(R.id.tv_lsposed_status);
        tvLsposedDetail = findViewById(R.id.tv_lsposed_detail);
        btnOpenDeepSeek = findViewById(R.id.btn_open_deepseek);

        lblChatsSection = findViewById(R.id.lbl_chats_section);
        tvChatsSummary = findViewById(R.id.tv_chats_summary);
        btnRefreshChats = findViewById(R.id.btn_refresh_chats);

        btnSync = findViewById(R.id.btn_sync);
        btnMenu = findViewById(R.id.btn_menu);

        switchService.setOnCheckedChangeListener((v, checked) -> {
            if (checked) KeepAliveService.start(this);
            else KeepAliveService.stop(this);
            refreshUi();
        });

        btnSync.setOnClickListener(v -> {
            DeepSeekRepository.get(this).refreshChatsAsync();
            Toast.makeText(this, tr("Синхронизация...", "Syncing..."), Toast.LENGTH_SHORT).show();
        });

        btnMenu.setOnClickListener(v -> showSettingsDialog());

        btnBattery.setOnClickListener(v -> openBatterySettings());
        btnOpenDeepSeek.setOnClickListener(v -> launchDeepSeek());
        btnRefreshChats.setOnClickListener(v -> DeepSeekRepository.get(this).refreshChatsAsync());
    }

    private String tr(String ru, String en) {
        return "en".equals(DeepSeekRepository.get(this).getLang()) ? en : ru;
    }

    private int getSysColor(String name, int fallback) {
        try {
            int id = getResources().getIdentifier(name, "color", "android");
            if (id != 0) return getColor(id);
        } catch (Throwable ignored) {}
        return fallback;
    }

    private void applyAdaptiveMaterialYouTheme() {
        String mode = getSharedPreferences(PREFS, MODE_PRIVATE).getString("theme_mode", "auto");
        if ("dark".equals(mode)) isDark = true;
        else if ("light".equals(mode)) isDark = false;
        else {
            int night = getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK;
            isDark = (night == Configuration.UI_MODE_NIGHT_YES);
        }

        if (isDark) {
            bgColor = getSysColor("system_neutral1_900", 0xFF141218);
            cardColor = getSysColor("system_neutral1_800", 0xFF211F26);
            accentColor = getSysColor("system_accent1_200", 0xFFD0BCFF);
            onAccentColor = getSysColor("system_accent1_800", 0xFF381E72);
            tonalColor = getSysColor("system_accent1_700", 0xFF332D41);
            onTonalColor = getSysColor("system_accent1_100", 0xFFEADDFF);
            primaryTextColor = getSysColor("system_neutral1_50", 0xFFE6E0E9);
            secondaryTextColor = getSysColor("system_neutral2_200", 0xFFCAC4D0);
            okGreenColor = 0xFFA8DAB5;
            warnRedColor = 0xFFFF5252;
        } else {
            bgColor = getSysColor("system_neutral1_10", 0xFFFEF7FF);
            cardColor = getSysColor("system_neutral1_50", 0xFFF3EDF7);
            accentColor = getSysColor("system_accent1_600", 0xFF6750A4);
            onAccentColor = 0xFFFFFFFF;
            tonalColor = getSysColor("system_accent1_100", 0xFFEADDFF);
            onTonalColor = getSysColor("system_accent1_900", 0xFF21005D);
            primaryTextColor = getSysColor("system_neutral1_900", 0xFF1D1B20);
            secondaryTextColor = getSysColor("system_neutral2_700", 0xFF49454F);
            okGreenColor = 0xFF1B8E3E;
            warnRedColor = 0xFFB3261E;
        }

        Window win = getWindow();
        win.setStatusBarColor(bgColor);
        win.setNavigationBarColor(bgColor);
        int flags = win.getDecorView().getSystemUiVisibility();
        int lightFlags = View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
        win.getDecorView().setSystemUiVisibility(isDark ? (flags & ~lightFlags) : (flags | lightFlags));

        rootScroll.setBackgroundColor(bgColor);
        tvTitle.setTextColor(primaryTextColor);
        tvSubtitle.setTextColor(secondaryTextColor);

        styleCard(cardService);
        styleCard(cardLsposed);
        styleCard(cardChats);

        lblServiceSection.setTextColor(secondaryTextColor);
        tvServiceTitle.setTextColor(primaryTextColor);
// tvBatteryHint color set dynamically in refreshUi()
        stylePillButton(btnBattery, tonalColor, onTonalColor);

        lblLsposedSection.setTextColor(secondaryTextColor);
        tvLsposedDetail.setTextColor(secondaryTextColor);
        stylePillButton(btnOpenDeepSeek, accentColor, onAccentColor);

        lblChatsSection.setTextColor(secondaryTextColor);
        tvChatsSummary.setTextColor(primaryTextColor);
        stylePillButton(btnRefreshChats, tonalColor, onTonalColor);

        btnSync.setColors(tonalColor, onTonalColor);
        btnMenu.setColors(tonalColor, onTonalColor);
        attachExpressivePress(btnSync, 21f, onTonalColor);
        attachExpressivePress(btnMenu, 21f, onTonalColor);
        switchService.setColors(accentColor, isDark ? 0xFF36343B : 0xFFE6E0E9,
                onAccentColor, secondaryTextColor, secondaryTextColor);
    }

    private void styleCard(View v) {
        GradientDrawable gd = new GradientDrawable();
        gd.setColor(cardColor);
        gd.setCornerRadius(28f * getResources().getDisplayMetrics().density);
        v.setBackground(gd);
    }

    private void stylePillButton(Button b, int bg, int fg) {
        float r = 50f * getResources().getDisplayMetrics().density;
        GradientDrawable content = new GradientDrawable();
        content.setColor(bg);
        content.setCornerRadius(r);
        GradientDrawable mask = new GradientDrawable();
        mask.setColor(Color.WHITE);
        mask.setCornerRadius(r);
        int rippleColor = (fg & 0x00FFFFFF) | 0x33000000;
        b.setBackground(new RippleDrawable(ColorStateList.valueOf(rippleColor), content, mask));
        b.setTextColor(fg);
        attachSpringTouch(b);
    }

    private void attachExpressivePress(View v, float radiusDp, int fgColor) {
        float r = radiusDp * getResources().getDisplayMetrics().density;
        GradientDrawable mask = new GradientDrawable();
        mask.setColor(Color.WHITE);
        mask.setCornerRadius(r);
        int rippleColor = (fgColor & 0x00FFFFFF) | 0x33000000;
        v.setForeground(new RippleDrawable(ColorStateList.valueOf(rippleColor), null, mask));
        attachSpringTouch(v);
    }

    private void attachSpringTouch(View v) {
        v.setOnTouchListener((view, ev) -> {
            switch (ev.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    view.animate().scaleX(0.96f).scaleY(0.96f).setDuration(90).start();
                    break;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    view.animate().scaleX(1f).scaleY(1f).setDuration(220)
                            .setInterpolator(new OvershootInterpolator(1.6f)).start();
                    break;
            }
            return false;
        });
    }

    private void refreshUi() {
        DeepSeekRepository repo = DeepSeekRepository.get(this);
        repo.detectWatchModel(this);
        String wm = repo.getWatchModel();
        tvSubtitle.setText((wm.isEmpty() ? tr("Часы не найдены", "No watch detected") : wm)
                + " • " + tr("Компаньон", "Companion"));

        lblServiceSection.setText(tr("МОСТ С ЧАСАМИ", "WATCH BRIDGE"));
        tvServiceTitle.setText(tr("Фоновый сервис", "Background Service"));
        boolean svcOn = KeepAliveService.isRunning();
        switchService.setChecked(svcOn, false);
        tvServiceStatus.setText(svcOn
                ? tr("Активен на 127.0.0.1:18766", "Active on 127.0.0.1:18766")
                : tr("Остановлен", "Stopped"));
        tvServiceStatus.setTextColor(svcOn ? okGreenColor : warnRedColor);

        PowerManager pm = (PowerManager) getSystemService(POWER_SERVICE);
        boolean ignoring = pm != null && pm.isIgnoringBatteryOptimizations(getPackageName());
        tvBatteryHint.setText(ignoring
                ? tr("Оптимизация батареи: ОТКЛЮЧЕНА ✓", "Battery optimization: DISABLED ✓")
                : tr("Оптимизация батареи: ВКЛЮЧЕНА ✕", "Battery optimization: ENABLED ✕"));
        tvBatteryHint.setTextColor(ignoring ? okGreenColor : warnRedColor);
        btnBattery.setText(tr("Настройки батареи", "Battery Settings"));

        lblLsposedSection.setText(tr("РАЗРЕШЕНИЯ", "PERMISSIONS"));
        boolean hookAlive = repo.isHookAlive();
        boolean hookReady = repo.isHookReady();
        if (!hookAlive) {
            tvLsposedStatus.setText(tr("Разрешение LSPosed: НЕТ СВЯЗИ ✕", "LSPosed permission: NOT DETECTED ✕"));
            tvLsposedStatus.setTextColor(warnRedColor);
            tvLsposedDetail.setText(tr(
                    "Памятка: включите модуль DeepSeek Companion в LSPosed, выберите в области применения DeepSeek (com.deepseek.chat) и перезапустите DeepSeek (откройте его хотя бы один раз).",
                    "Guide: Enable DeepSeek Companion in LSPosed, select DeepSeek (com.deepseek.chat) in scope, and restart/open DeepSeek at least once."
            ));
        } else if (!hookReady) {
            tvLsposedStatus.setText(tr("Разрешение LSPosed: ЕСТЬ ✓ (ожидание токена)", "LSPosed permission: GRANTED ✓ (waiting token)"));
            tvLsposedStatus.setTextColor(accentColor);
            tvLsposedDetail.setText(tr(
                    "Памятка: разрешение LSPosed есть! Откройте любой чат в приложении DeepSeek, чтобы перехватить токен сессии.",
                    "Guide: LSPosed permission is active! Open any chat in the DeepSeek app to capture your session token."
            ));
        } else {
            tvLsposedStatus.setText(tr("Разрешение LSPosed: ЕСТЬ ✓ • DeepSeek подключён ✓", "LSPosed permission: GRANTED ✓ • DeepSeek hooked ✓"));
            tvLsposedStatus.setTextColor(okGreenColor);
            tvLsposedDetail.setText(tr(
                    "Памятка: разрешение LSPosed активно, токен и заголовки перехвачены. Сообщения отправляются от вашего имени.",
                    "Guide: LSPosed permission is active, token & headers captured. Messages are sent as your account."
            ));
        }
        btnOpenDeepSeek.setText(tr("Открыть DeepSeek", "Open DeepSeek"));

        lblChatsSection.setText(tr("ЧАТЫ", "SYNCED CHATS"));
        int count = repo.getChatCount();
        String active = repo.getActiveChatTitle();
        String err = repo.getLastError();
        String sum = tr("Синхронизировано чатов: ", "Synced chats: ") + count;
        if (!active.isEmpty()) sum += "\n" + tr("Активный: ", "Active: ") + active;
        if (!err.isEmpty()) sum += "\n" + err;
        tvChatsSummary.setText(sum);
        btnRefreshChats.setText(tr("Обновить чаты", "Refresh Chats"));
    }

    private void openBatterySettings() {
        PowerManager pm = (PowerManager) getSystemService(POWER_SERVICE);
        boolean ignoring = pm != null && pm.isIgnoringBatteryOptimizations(getPackageName());
        if (!ignoring) {
            try {
                Intent i = new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS);
                i.setData(Uri.parse("package:" + getPackageName()));
                startActivity(i);
                return;
            } catch (Throwable ignored) {}
        }
        try {
            Intent i = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS);
            i.setData(Uri.parse("package:" + getPackageName()));
            startActivity(i);
        } catch (Throwable t) {
            try { startActivity(new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)); } catch (Throwable ignored) {}
        }
    }

    private void launchDeepSeek() {
        Intent i = getPackageManager().getLaunchIntentForPackage("com.deepseek.chat");
        if (i != null) {
            startActivity(i);
        } else {
            Toast.makeText(this, tr("DeepSeek не установлен", "DeepSeek not installed"), Toast.LENGTH_SHORT).show();
        }
    }

    private void showSettingsDialog() {
        Dialog dlg = new Dialog(this);
        dlg.requestWindowFeature(Window.FEATURE_NO_TITLE);
        if (dlg.getWindow() != null) dlg.getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));

        float d = getResources().getDisplayMetrics().density;
        int pad16 = (int) (16 * d);
        int pad12 = (int) (12 * d);
        int pad20 = (int) (20 * d);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(pad20, pad20, pad20, pad20);
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(26 * d);
        root.setBackground(bg);

        LinearLayout headerRow = new LinearLayout(this);
        headerRow.setOrientation(LinearLayout.HORIZONTAL);
        headerRow.setGravity(Gravity.CENTER_VERTICAL);
        headerRow.setPadding(0, 0, 0, pad12);

        TextView title = new TextView(this);
        title.setTextSize(22f);
        title.setTypeface(null, android.graphics.Typeface.BOLD);
        LinearLayout.LayoutParams tLp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        headerRow.addView(title, tLp);

        Button btnClose = new Button(this);
        btnClose.setText("✕");
        btnClose.setTextSize(16f);
        btnClose.setStateListAnimator(null);
        btnClose.setPadding(0, 0, 0, 0);
        LinearLayout.LayoutParams cLp = new LinearLayout.LayoutParams((int) (38 * d), (int) (38 * d));
        btnClose.setOnClickListener(v -> dlg.dismiss());
        headerRow.addView(btnClose, cLp);
        root.addView(headerRow);

        LinearLayout.LayoutParams cardLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        cardLp.topMargin = pad12;

        LinearLayout.LayoutParams rowLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        rowLp.topMargin = pad12;

        // Section 1: Theme Card
        LinearLayout themeCard = new LinearLayout(this);
        themeCard.setOrientation(LinearLayout.VERTICAL);
        themeCard.setPadding(pad16, pad16, pad16, pad16);
        GradientDrawable themeCardBg = new GradientDrawable();
        themeCardBg.setCornerRadius(24 * d);
        themeCard.setBackground(themeCardBg);
        root.addView(themeCard, cardLp);

        TextView tTheme = new TextView(this);
        tTheme.setTextSize(11f);
        tTheme.setTypeface(null, android.graphics.Typeface.BOLD);
        themeCard.addView(tTheme);

        LinearLayout themeRow = new LinearLayout(this);
        themeRow.setOrientation(LinearLayout.HORIZONTAL);
        themeCard.addView(themeRow, rowLp);

        // Section 2: Language Card
        LinearLayout langCard = new LinearLayout(this);
        langCard.setOrientation(LinearLayout.VERTICAL);
        langCard.setPadding(pad16, pad16, pad16, pad16);
        GradientDrawable langCardBg = new GradientDrawable();
        langCardBg.setCornerRadius(24 * d);
        langCard.setBackground(langCardBg);
        root.addView(langCard, cardLp);

        TextView tLang = new TextView(this);
        tLang.setTextSize(11f);
        tLang.setTypeface(null, android.graphics.Typeface.BOLD);
        langCard.addView(tLang);

        LinearLayout langRow = new LinearLayout(this);
        langRow.setOrientation(LinearLayout.HORIZONTAL);
        langCard.addView(langRow, rowLp);

        // Section 3: Export logs
        Button exp = new Button(this);
        exp.setAllCaps(false);
        exp.setStateListAnimator(null);
        LinearLayout.LayoutParams expLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, (int) (44 * d));
        expLp.topMargin = pad16;
        exp.setOnClickListener(v -> {
            ClipboardManager cm = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
            if (cm != null) {
                cm.setPrimaryClip(ClipData.newPlainText("DeepSeek Logs",
                        DeepSeekRepository.get(this).getDiagnostics()));
                Toast.makeText(this, tr("Скопировано", "Copied"), Toast.LENGTH_SHORT).show();
            }
        });
        root.addView(exp, expLp);

        // Section 4: Credits Card
        LinearLayout aboutCard = new LinearLayout(this);
        aboutCard.setOrientation(LinearLayout.VERTICAL);
        aboutCard.setGravity(Gravity.CENTER_HORIZONTAL);
        aboutCard.setPadding(pad16, pad16, pad16, pad16);
        GradientDrawable aboutCardBg = new GradientDrawable();
        aboutCardBg.setCornerRadius(24 * d);
        aboutCard.setBackground(aboutCardBg);
        root.addView(aboutCard, cardLp);

        TextView tvMadeBy = new TextView(this);
        tvMadeBy.setTextSize(16f);
        tvMadeBy.setTypeface(null, android.graphics.Typeface.BOLD);
        tvMadeBy.setGravity(Gravity.CENTER);
        aboutCard.addView(tvMadeBy);

        TextView tvWithAg = new TextView(this);
        tvWithAg.setTextSize(12f);
        tvWithAg.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams agLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        agLp.topMargin = (int) (4 * d);
        aboutCard.addView(tvWithAg, agLp);

        final Runnable[] refreshDlg = new Runnable[1];
        refreshDlg[0] = () -> {
            bg.setColor(bgColor);
            themeCardBg.setColor(cardColor);
            langCardBg.setColor(cardColor);
            aboutCardBg.setColor(cardColor);

            title.setText(tr("Настройки", "Settings"));
            title.setTextColor(primaryTextColor);
            stylePillButton(btnClose, tonalColor, onTonalColor);
            tTheme.setText(tr("ТЕМА", "THEME"));
            tTheme.setTextColor(secondaryTextColor);
            tLang.setText(tr("ЯЗЫК", "LANGUAGE"));
            tLang.setTextColor(secondaryTextColor);
            exp.setText(tr("Экспорт логов", "Export logs"));
            stylePillButton(exp, tonalColor, onTonalColor);
            tvMadeBy.setText(tr("Сделано visEXE", "Created by visEXE"));
            tvMadeBy.setTextColor(primaryTextColor);
            tvWithAg.setText(tr("С помощью Antigravity :)", "With Antigravity :)"));
            tvWithAg.setTextColor(secondaryTextColor);

            themeRow.removeAllViews();
            String curTheme = getSharedPreferences(PREFS, MODE_PRIVATE).getString("theme_mode", "auto");
            addSegmentedOption(themeRow, tr("Авто", "Auto"), "auto".equals(curTheme), () -> {
                getSharedPreferences(PREFS, MODE_PRIVATE).edit().putString("theme_mode", "auto").apply();
                applyAdaptiveMaterialYouTheme();
                refreshUi();
                refreshDlg[0].run();
            });
            addSegmentedOption(themeRow, tr("Светлая", "Light"), "light".equals(curTheme), () -> {
                getSharedPreferences(PREFS, MODE_PRIVATE).edit().putString("theme_mode", "light").apply();
                applyAdaptiveMaterialYouTheme();
                refreshUi();
                refreshDlg[0].run();
            });
            addSegmentedOption(themeRow, tr("Тёмная", "Dark"), "dark".equals(curTheme), () -> {
                getSharedPreferences(PREFS, MODE_PRIVATE).edit().putString("theme_mode", "dark").apply();
                applyAdaptiveMaterialYouTheme();
                refreshUi();
                refreshDlg[0].run();
            });

            langRow.removeAllViews();
            String curLang = DeepSeekRepository.get(this).getLang();
            addSegmentedOption(langRow, "Русский", "ru".equals(curLang), () -> {
                DeepSeekRepository.get(this).setLang("ru");
                refreshUi();
                refreshDlg[0].run();
            });
            addSegmentedOption(langRow, "English", "en".equals(curLang), () -> {
                DeepSeekRepository.get(this).setLang("en");
                refreshUi();
                refreshDlg[0].run();
            });
        };

        refreshDlg[0].run();

        ScrollView sv = new ScrollView(this);
        sv.addView(root);
        dlg.setContentView(sv);
        dlg.show();
        if (dlg.getWindow() != null) {
            dlg.getWindow().setLayout((int) (320 * d), LinearLayout.LayoutParams.WRAP_CONTENT);
        }
    }

    private void addSegmentedOption(LinearLayout row, String label, boolean selected, Runnable onClick) {
        float d = getResources().getDisplayMetrics().density;
        float rPill = 22f * d;
        float rRect = 10f * d;
        Button b = new Button(this);
        b.setText(label);
        b.setAllCaps(false);
        b.setTextSize(13f);
        b.setStateListAnimator(null);

        GradientDrawable gd = new GradientDrawable();
        gd.setColor(selected ? accentColor : tonalColor);
        gd.setCornerRadius(selected ? rRect : rPill);
        GradientDrawable mask = new GradientDrawable();
        mask.setColor(Color.WHITE);
        mask.setCornerRadius(rPill);
        int rip = ((selected ? onAccentColor : onTonalColor) & 0x00FFFFFF) | 0x33000000;
        b.setBackground(new RippleDrawable(ColorStateList.valueOf(rip), gd, mask));
        b.setTextColor(selected ? onAccentColor : onTonalColor);
        b.setTag(selected);
        attachSpringTouch(b);

        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, (int) (42 * d), 1f);
        lp.setMarginEnd((int) (6 * d));
        b.setLayoutParams(lp);
        b.setGravity(Gravity.CENTER);

        b.setOnClickListener(v -> {
            for (int i = 0; i < row.getChildCount(); i++) {
                View child = row.getChildAt(i);
                if (child instanceof Button && child.getBackground() instanceof RippleDrawable) {
                    Button cb = (Button) child;
                    GradientDrawable cgd = (GradientDrawable) ((RippleDrawable) cb.getBackground()).getDrawable(0);
                    boolean wasSel = Boolean.TRUE.equals(cb.getTag());
                    boolean nowSel = (cb == b);
                    if (wasSel != nowSel) {
                        cb.setTag(nowSel);
                        GradientDrawable cmask = (GradientDrawable) ((RippleDrawable) cb.getBackground()).getDrawable(1);
                        animateMorph(cb, cgd, cmask,
                                wasSel ? rRect : rPill, nowSel ? rRect : rPill,
                                wasSel ? accentColor : tonalColor, nowSel ? accentColor : tonalColor,
                                wasSel ? onAccentColor : onTonalColor, nowSel ? onAccentColor : onTonalColor);
                    }
                }
            }
            b.postDelayed(onClick, 230);
        });
        row.addView(b);
    }

    private void animateMorph(Button b, GradientDrawable gd, GradientDrawable mask, float rFrom, float rTo,
                              int bgFrom, int bgTo, int fgFrom, int fgTo) {
        ArgbEvaluator eval = new ArgbEvaluator();
        ValueAnimator va = ValueAnimator.ofFloat(0f, 1f);
        va.setDuration(220);
        va.setInterpolator(new AccelerateDecelerateInterpolator());
        va.addUpdateListener(a -> {
            float f = (Float) a.getAnimatedValue();
            float r = rFrom + (rTo - rFrom) * f;
            gd.setCornerRadius(r);
            if (mask != null) mask.setCornerRadius(r);
            gd.setColor((Integer) eval.evaluate(f, bgFrom, bgTo));
            b.setTextColor((Integer) eval.evaluate(f, fgFrom, fgTo));
        });
        va.start();
    }
}
