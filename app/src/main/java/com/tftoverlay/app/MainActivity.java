package com.tftoverlay.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.text.InputType;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.WindowInsets;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;
import android.content.pm.PackageInstaller;

import java.util.List;

public class MainActivity extends Activity {

    /** Shown in the app under the intro; also the release notes of this version. */
    private static final String PATCH_NOTES =
            "각 스마트폰 화면 해상도에 맞게 오버레이 버튼이 아이템 크기에 맞춰집니다.";

    private static final int GOLD = Color.parseColor("#E8B64C");
    private static final int TEXT = Color.parseColor("#D0D6DE");
    private static final int MUTED = Color.parseColor("#8FA3B8");

    private TextView status;
    private Button permissionButton;
    private Button startButton;
    private LinearLayout siteRows;
    private Button updateButton;
    private Updater.Release pendingRelease;
    private TextView versionLabel;
    private boolean checking;
    private long lastCheck;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        int pad = dp(20);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(pad, pad, pad, pad);

        TextView title = new TextView(this);
        title.setText("롤체 오버레이");
        title.setTextSize(26);
        title.setTextColor(GOLD);
        title.setGravity(Gravity.CENTER);
        root.addView(title);

        // Version and update status; tap to check again.
        versionLabel = new TextView(this);
        versionLabel.setText("버전 " + BuildConfig.VERSION_NAME);
        versionLabel.setTextSize(12);
        versionLabel.setTextColor(MUTED);
        versionLabel.setGravity(Gravity.CENTER);
        versionLabel.setPadding(0, dp(4), 0, dp(4));
        if (Updater.enabled()) versionLabel.setOnClickListener(v -> checkForUpdate());
        root.addView(versionLabel);

        // Shown only when GitHub has a newer release.
        updateButton = new Button(this);
        updateButton.setVisibility(View.GONE);
        updateButton.setTextColor(Color.parseColor("#1B2A3A"));
        updateButton.setBackgroundColor(GOLD);
        updateButton.setOnClickListener(v -> startUpdate());
        root.addView(updateButton, fullWidth());

        TextView desc = new TextView(this);
        desc.setText("게임 위에 떠 있는 버튼을 누르면 메타 덱 사이트가 열려요.");
        desc.setTextSize(14);
        desc.setTextColor(TEXT);
        desc.setPadding(0, dp(12), 0, dp(12));
        root.addView(desc);

        // What changed in this version: a framed box under the intro.
        TextView notesTitle = new TextView(this);
        notesTitle.setText("패치노트 · v" + BuildConfig.VERSION_NAME);
        notesTitle.setTextSize(13);
        notesTitle.setTextColor(GOLD);
        notesTitle.setTypeface(Typeface.DEFAULT_BOLD);
        TextView notesBody = new TextView(this);
        notesBody.setText(PATCH_NOTES);
        notesBody.setTextSize(14);
        notesBody.setTextColor(TEXT);
        notesBody.setPadding(0, dp(6), 0, 0);
        LinearLayout notes = new LinearLayout(this);
        notes.setOrientation(LinearLayout.VERTICAL);
        notes.setPadding(dp(14), dp(12), dp(14), dp(12));
        GradientDrawable notesBg = new GradientDrawable();
        notesBg.setColor(Color.parseColor("#1A2633"));
        notesBg.setStroke(dp(1), Color.parseColor("#8C6E2E"));
        notesBg.setCornerRadius(dp(8));
        notes.setBackground(notesBg);
        notes.addView(notesTitle);
        notes.addView(notesBody);
        LinearLayout.LayoutParams notesLp = fullWidth();
        notesLp.bottomMargin = dp(16);
        root.addView(notes, notesLp);

        status = new TextView(this);
        status.setTextSize(14);
        status.setGravity(Gravity.CENTER);
        root.addView(status);

        permissionButton = new Button(this);
        permissionButton.setText("1. '다른 앱 위에 표시' 권한 허용");
        permissionButton.setOnClickListener(v -> startActivity(new Intent(
                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                Uri.parse("package:" + getPackageName()))));
        root.addView(permissionButton, fullWidth());

        startButton = new Button(this);
        startButton.setText("2. 오버레이 시작");
        startButton.setOnClickListener(v -> {
            startForegroundService(new Intent(this, OverlayService.class));
            moveTaskToBack(true);
        });
        root.addView(startButton, fullWidth());

        Button stopButton = new Button(this);
        stopButton.setText("오버레이 종료");
        stopButton.setOnClickListener(v -> startService(
                new Intent(this, OverlayService.class).setAction(OverlayService.ACTION_STOP)));
        root.addView(stopButton, fullWidth());

        Switch autoClose = new Switch(this);
        autoClose.setText("게임 화면을 누르면 창 자동으로 접기");
        autoClose.setTextColor(TEXT);
        autoClose.setTextSize(15);
        autoClose.setPadding(0, dp(12), 0, dp(4));
        autoClose.setChecked(Sites.prefs(this).getBoolean("autoClose", false));
        // The default switch colors vanish on this dark background: off = light gray, on = gold.
        int[][] states = {{android.R.attr.state_checked}, {}};
        autoClose.setThumbTintList(new ColorStateList(states,
                new int[]{GOLD, Color.parseColor("#C9D1DA")}));
        autoClose.setTrackTintList(new ColorStateList(states,
                new int[]{Color.parseColor("#8C6E2E"), Color.parseColor("#4A5563")}));
        autoClose.setOnCheckedChangeListener((b, on) ->
                Sites.prefs(this).edit().putBoolean("autoClose", on).apply());
        root.addView(autoClose, fullWidth());

        Switch align = new Switch(this);
        align.setText("아이템 칸에 맞추기");
        align.setTextColor(TEXT);
        align.setTextSize(15);
        align.setPadding(0, dp(12), 0, 0);
        align.setChecked(Sites.prefs(this).getBoolean("alignItems", true));
        align.setThumbTintList(new ColorStateList(states,
                new int[]{GOLD, Color.parseColor("#C9D1DA")}));
        align.setTrackTintList(new ColorStateList(states,
                new int[]{Color.parseColor("#8C6E2E"), Color.parseColor("#4A5563")}));
        align.setOnCheckedChangeListener((b, on) ->
                Sites.prefs(this).edit().putBoolean("alignItems", on).apply());
        root.addView(align, fullWidth());

        TextView alignHint = new TextView(this);
        alignHint.setText("버튼을 왼쪽에 놓으면 게임 아이템 칸 크기·위치에 딱 맞춰져요. "
                + "폴드를 접거나 펴도 같은 칸으로 따라가요. 오른쪽에 두면 아래 크기 설정을 써요.");
        alignHint.setTextColor(Color.parseColor("#8A96A3"));
        alignHint.setTextSize(13);
        root.addView(alignHint, fullWidth());


        // Bubble size slider; a running overlay picks the change up right away.
        int savedSize = Sites.prefs(this).getInt("bubbleSize", OverlayService.DEFAULT_BUBBLE_DP);
        TextView sizeLabel = new TextView(this);
        sizeLabel.setTextColor(TEXT);
        sizeLabel.setTextSize(15);
        sizeLabel.setPadding(0, dp(16), 0, 0);
        sizeLabel.setText("버튼 크기: " + savedSize + "dp");
        root.addView(sizeLabel, fullWidth());

        SeekBar sizeBar = new SeekBar(this);
        sizeBar.setMax(OverlayService.MAX_BUBBLE_DP - OverlayService.MIN_BUBBLE_DP);
        sizeBar.setProgress(savedSize - OverlayService.MIN_BUBBLE_DP);
        sizeBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar bar, int progress, boolean fromUser) {
                int size = OverlayService.MIN_BUBBLE_DP + progress;
                sizeLabel.setText("버튼 크기: " + size + "dp"
                        + (size == OverlayService.DEFAULT_BUBBLE_DP ? " (기본)" : ""));
                Sites.prefs(MainActivity.this).edit().putInt("bubbleSize", size).apply();
            }

            @Override
            public void onStartTrackingTouch(SeekBar bar) {}

            @Override
            public void onStopTrackingTouch(SeekBar bar) {}
        });
        root.addView(sizeBar, fullWidth());

        // ----- site management -----
        TextView sitesHeader = new TextView(this);
        sitesHeader.setText("사이트 목록");
        sitesHeader.setTextSize(20);
        sitesHeader.setTextColor(GOLD);
        sitesHeader.setPadding(0, dp(28), 0, dp(4));
        root.addView(sitesHeader);

        TextView sitesHint = new TextView(this);
        sitesHint.setText("오버레이 창에서 사이트 이름을 누르면 이 순서대로 나와요.");
        sitesHint.setTextSize(13);
        sitesHint.setTextColor(MUTED);
        sitesHint.setPadding(0, 0, 0, dp(8));
        root.addView(sitesHint);

        siteRows = new LinearLayout(this);
        siteRows.setOrientation(LinearLayout.VERTICAL);
        root.addView(siteRows);

        EditText nameInput = new EditText(this);
        nameInput.setHint("이름 (예: 롤체지지)");
        nameInput.setSingleLine(true);
        root.addView(nameInput, fullWidth());

        EditText urlInput = new EditText(this);
        urlInput.setHint("주소 (예: lolchess.gg/meta)");
        urlInput.setSingleLine(true);
        urlInput.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        root.addView(urlInput, fullWidth());

        Button addButton = new Button(this);
        addButton.setText("+ 사이트 추가");
        addButton.setOnClickListener(v -> {
            String name = nameInput.getText().toString().trim();
            String url = Sites.normalizeUrl(urlInput.getText().toString());
            if (url.isEmpty() || !url.contains(".")) {
                toast("주소를 확인해 주세요");
                return;
            }
            if (name.isEmpty()) name = Uri.parse(url).getHost();
            List<Sites.Site> list = Sites.load(this);
            for (Sites.Site s : list) {
                if (s.url.equals(url)) {
                    toast("이미 있는 사이트예요");
                    return;
                }
            }
            list.add(new Sites.Site(name, url));
            Sites.save(this, list);
            nameInput.setText("");
            urlInput.setText("");
            refreshSites();
            toast(name + " 추가됨");
        });
        root.addView(addButton, fullWidth());

        Button resetButton = new Button(this);
        resetButton.setText("기본 목록으로 되돌리기");
        resetButton.setOnClickListener(v -> new AlertDialog.Builder(this)
                .setMessage("추가한 사이트가 지워지고 기본 목록으로 돌아가요.")
                .setPositiveButton("되돌리기", (d, w) -> {
                    Sites.save(this, Sites.defaults());
                    refreshSites();
                })
                .setNegativeButton("취소", null)
                .show());
        root.addView(resetButton, fullWidth());

        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(Color.parseColor("#121A24"));
        scroll.addView(root);
        // Android 15 draws apps edge to edge: pad the content clear of the
        // status bar, camera cutout and navigation bar so nothing is hidden.
        scroll.setClipToPadding(false);
        if (Build.VERSION.SDK_INT >= 30) {
            scroll.setOnApplyWindowInsetsListener((v, insets) -> {
                android.graphics.Insets bars = insets.getInsets(
                        WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
                v.setPadding(bars.left, bars.top, bars.right, bars.bottom);
                return insets;
            });
        }
        setContentView(scroll);

        if (Build.VERSION.SDK_INT >= 33) {
            requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"}, 1);
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        // Check again whenever the app comes back, but not while an update is downloading.
        boolean downloading = pendingRelease != null && !updateButton.isEnabled();
        if (Updater.enabled() && !downloading
                && System.currentTimeMillis() - lastCheck > CHECK_INTERVAL_MS) {
            checkForUpdate();
        }
        boolean granted = Settings.canDrawOverlays(this);
        permissionButton.setEnabled(!granted);
        startButton.setEnabled(granted);
        if (granted) {
            status.setText("권한 허용됨 ✓");
            status.setTextColor(Color.parseColor("#7BD88F"));
        } else {
            status.setText("먼저 권한을 허용해 주세요");
            status.setTextColor(Color.parseColor("#FF8A80"));
        }
        refreshSites();
    }

    private void refreshSites() {
        siteRows.removeAllViews();
        List<Sites.Site> list = Sites.load(this);
        for (int i = 0; i < list.size(); i++) {
            final int index = i;
            Sites.Site s = list.get(i);

            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(0, dp(4), 0, dp(4));

            LinearLayout texts = new LinearLayout(this);
            texts.setOrientation(LinearLayout.VERTICAL);
            TextView name = new TextView(this);
            name.setText(s.name);
            name.setTextSize(16);
            name.setTextColor(TEXT);
            name.setTypeface(Typeface.DEFAULT_BOLD);
            TextView url = new TextView(this);
            url.setText(s.url);
            url.setTextSize(12);
            url.setTextColor(MUTED);
            url.setSingleLine(true);
            url.setEllipsize(TextUtils.TruncateAt.END);
            texts.addView(name);
            texts.addView(url);
            row.addView(texts, new LinearLayout.LayoutParams(0,
                    LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

            row.addView(rowButton("▲", i > 0, v -> move(index, -1)));
            row.addView(rowButton("▼", i < list.size() - 1, v -> move(index, 1)));
            row.addView(rowButton("✕", list.size() > 1, v -> confirmDelete(index)));

            siteRows.addView(row);
        }
    }

    private void move(int index, int delta) {
        List<Sites.Site> list = Sites.load(this);
        Sites.Site s = list.remove(index);
        list.add(index + delta, s);
        Sites.save(this, list);
        refreshSites();
    }

    private void confirmDelete(int index) {
        List<Sites.Site> list = Sites.load(this);
        new AlertDialog.Builder(this)
                .setMessage(list.get(index).name + " 을(를) 목록에서 지울까요?")
                .setPositiveButton("지우기", (d, w) -> {
                    list.remove(index);
                    Sites.save(this, list);
                    refreshSites();
                })
                .setNegativeButton("취소", null)
                .show();
    }

    private TextView rowButton(String label, boolean enabled, View.OnClickListener l) {
        TextView b = new TextView(this);
        b.setText(label);
        b.setTextSize(16);
        b.setGravity(Gravity.CENTER);
        b.setTextColor(enabled ? TEXT : Color.parseColor("#3A4756"));
        b.setEnabled(enabled);
        b.setOnClickListener(l);
        b.setLayoutParams(new LinearLayout.LayoutParams(dp(40), dp(40)));
        return b;
    }

    private static final long CHECK_INTERVAL_MS = 30_000;

    private void checkForUpdate() {
        if (checking) return;
        checking = true;
        String current = "버전 " + BuildConfig.VERSION_NAME;
        versionLabel.setText(current + " · 업데이트 확인 중…");
        versionLabel.setTextColor(MUTED);
        Updater.check((release, error) -> {
            checking = false;
            lastCheck = System.currentTimeMillis();
            if (release != null) {
                pendingRelease = release;
                versionLabel.setText(current + " · 새 버전 " + release.versionName + " 있어요");
                versionLabel.setTextColor(GOLD);
                updateButton.setText("새 버전 " + release.versionName + " 업데이트");
                updateButton.setEnabled(true);
                updateButton.setVisibility(View.VISIBLE);
            } else if (error == null) {
                pendingRelease = null;
                updateButton.setVisibility(View.GONE);
                versionLabel.setText(current + " · 최신 버전이에요 ✓");
                versionLabel.setTextColor(Color.parseColor("#7FC98A"));
            } else {
                versionLabel.setText(current + " · 업데이트 확인 실패 (눌러서 다시 확인)");
                versionLabel.setTextColor(Color.parseColor("#E07A6B"));
            }
        });
    }

    private void startUpdate() {
        if (pendingRelease == null) return;
        // First time: Android asks to allow installs from this app, then the user taps again.
        if (!Updater.ensureInstallAllowed(this)) {
            toast("'이 출처 허용'을 켠 뒤 다시 눌러 주세요");
            return;
        }
        updateButton.setEnabled(false);
        updateButton.setText("다운로드 중…");
        Updater.install(this, pendingRelease, (r, error) -> {
            if (error != null) {
                toast("업데이트 실패: " + error);
                updateButton.setEnabled(true);
                updateButton.setText("새 버전 " + pendingRelease.versionName + " 업데이트");
            }
        });
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        if (!Updater.ACTION_INSTALL_STATUS.equals(intent.getAction())) return;
        int status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE);
        if (status == PackageInstaller.STATUS_PENDING_USER_ACTION) {
            // Android's own "install this update?" screen.
            Intent confirm = intent.getParcelableExtra(Intent.EXTRA_INTENT);
            if (confirm != null) startActivity(confirm);
        } else if (status != PackageInstaller.STATUS_SUCCESS) {
            String msg = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE);
            toast("업데이트 실패" + (msg != null ? ": " + msg : ""));
            updateButton.setEnabled(true);
            if (pendingRelease != null) {
                updateButton.setText("새 버전 " + pendingRelease.versionName + " 업데이트");
            }
        }
    }

    private void toast(String msg) {
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show();
    }

    private LinearLayout.LayoutParams fullWidth() {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(8);
        return lp;
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }
}
