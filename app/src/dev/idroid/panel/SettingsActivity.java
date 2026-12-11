// SPDX-License-Identifier: GPL-3.0-or-later

package dev.idroid.panel;

import android.app.Activity;
import android.app.AlertDialog;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.window.OnBackInvokedDispatcher;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;

/**
 * The app's settings: what the launcher's shortcut opens (a long press on the app's icon,
 * res/xml/shortcuts.xml). Checking for a new version (UpdateCheck), reporting a problem on
 * GitHub with this device's facts filled in, about the app, and the licenses. A task of its
 * own (AndroidManifest.xml), so that opening it leaves iOS's where it is.
 */
public final class SettingsActivity extends Activity {
    private enum Page { MAIN, ABOUT, LICENSES, TEXT }

    private static final int WHITE = 0xFFF5F5F7, GREY = 0xFF8E8E93, GREEN = 0xFF3DDC84, RED = 0xFFFF453A,
            CARD = 0xFF1C1C1E, LINE = 0xFF38383A;
    static final String SITE = "https://idroid.run";
    static final String SOURCE = "https://github.com/" + UpdateCheck.REPO;
    private static final int REQ_CAMERA = 101;

    private Page page = Page.MAIN;
    private String textAsset;  // the TEXT page's: an asset of the APK (the licenses)
    private TextView back, title;
    private LinearLayout body;
    private ScrollView scroll;
    private TextView updateDetail, logsDetail, gpuDriverDetail, turnipUbwcDetail, renderBoxDetail,
            refreshDetail, transparencyDetail, motionDetail, cameraDetail, restartDetail;
    private boolean checking, collecting, restarting;

    @Override
    protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Color.BLACK);
        root.setFitsSystemWindows(true);

        LinearLayout bar = new LinearLayout(this);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(dp(8), dp(12), dp(16), dp(4));
        back = new TextView(this);
        back.setText("‹");
        back.setTextSize(34);
        back.setTextColor(GREEN);
        back.setPadding(dp(8), 0, dp(12), dp(4));
        back.setOnClickListener(v -> goBack());
        bar.addView(back);
        title = new TextView(this);
        title.setTextSize(28);
        title.setTextColor(WHITE);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setSingleLine();
        title.setEllipsize(TextUtils.TruncateAt.END);
        bar.addView(title);
        root.addView(bar);

        scroll = new ScrollView(this);
        body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(dp(16), dp(8), dp(16), dp(24));
        scroll.addView(body);
        root.addView(scroll, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1));
        setContentView(root);

        if (saved != null) {
            page = Page.valueOf(saved.getString("page", Page.MAIN.name()));
            textAsset = saved.getString("text");
        }
        if (Build.VERSION.SDK_INT >= 33) takeBack();
        render();
    }

    @Override
    protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putString("page", page.name());
        out.putString("text", textAsset);
    }

    @android.annotation.TargetApi(33)
    private void takeBack() {
        getOnBackInvokedDispatcher().registerOnBackInvokedCallback(OnBackInvokedDispatcher.PRIORITY_DEFAULT, this::goBack);
    }

    @Override
    @SuppressWarnings("deprecation")
    public void onBackPressed() {  // before Android 13
        goBack();
    }

    private void goBack() {
        switch (page) {
            case MAIN: finish(); return;
            case TEXT: go(Page.LICENSES); return;
            default: go(Page.MAIN);
        }
    }

    private void go(Page p) {
        page = p;
        render();
        scroll.scrollTo(0, 0);
    }

    private void render() {
        body.removeAllViews();
        updateDetail = logsDetail = gpuDriverDetail = turnipUbwcDetail = renderBoxDetail =
                refreshDetail = transparencyDetail = motionDetail = restartDetail = null;
        switch (page) {
            case MAIN: main(); break;
            case ABOUT: about(); break;
            case LICENSES: licenses(); break;
            case TEXT: text(); break;
        }
    }

    // ---- the pages ----

    private void main() {
        title.setText(R.string.settings_title);
        LinearLayout g = group(null);
        updateDetail = row(g, getString(R.string.settings_update), getString(R.string.settings_version, version()), v -> checkUpdate());
        if (checking) updateDetail.setText(R.string.update_checking);
        g = group(getString(R.string.settings_graphics));
        if (Gpu.hasHost(this)) {
            gpuDriverDetail = row(g, getString(R.string.settings_gpu_driver), gpuDriverSummary(), v -> chooseGpuDriver());
            if (Gpu.hasTurnip(this)) {
                turnipUbwcDetail = row(g, getString(R.string.settings_turnip_ubwc), turnipUbwcSummary(), v -> toggleTurnipUbwc());
            }
            renderBoxDetail = row(g, getString(R.string.settings_renderbox), renderBoxSummary(), v -> chooseRenderBox());
            refreshDetail = row(g, getString(R.string.settings_refresh), refreshSummary(), v -> chooseRefresh());
        }
        transparencyDetail = row(g, getString(R.string.settings_reduce_transparency), transparencySummary(), v -> toggleTransparency());
        motionDetail = row(g, getString(R.string.settings_reduce_motion), motionSummary(), v -> toggleMotion());
        cameraDetail = row(g, getString(R.string.settings_camera), cameraSummary(), v -> toggleCamera());
        restartDetail = row(g, getString(R.string.settings_restart_ios), getString(R.string.settings_restart_ios_detail), v -> restartIos());
        if (restarting && restartDetail != null) restartDetail.setText(R.string.settings_restarting);
        g = group(null);
        row(g, getString(R.string.settings_feedback), getString(R.string.settings_feedback_detail), v -> feedback());
        logsDetail = row(g, getString(R.string.settings_logs), getString(R.string.settings_logs_detail), v -> shareLogs());
        if (collecting) logsDetail.setText(R.string.logs_collecting);
        g = group(null);
        row(g, getString(R.string.settings_about), null, v -> go(Page.ABOUT));
        row(g, getString(R.string.settings_licenses), null, v -> go(Page.LICENSES));
    }

    private void about() {
        title.setText(R.string.settings_about);
        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.VERTICAL);
        head.setGravity(Gravity.CENTER_HORIZONTAL);
        head.setPadding(0, dp(16), 0, dp(8));
        ImageView icon = new ImageView(this);
        icon.setImageDrawable(getApplicationInfo().loadIcon(getPackageManager()));
        head.addView(icon, new LinearLayout.LayoutParams(dp(88), dp(88)));
        TextView name = label(head, "iDroid", 24, WHITE);
        name.setTypeface(Typeface.DEFAULT_BOLD);
        name.setPadding(0, dp(10), 0, 0);
        name.setGravity(Gravity.CENTER_HORIZONTAL);
        label(head, getString(R.string.settings_version, version()), 14, GREY).setGravity(Gravity.CENTER_HORIZONTAL);
        body.addView(head);

        paragraph(getString(R.string.about_body));
        LinearLayout g = group(null);
        row(g, getString(R.string.about_site), "idroid.run", v -> UpdateCheck.open(this, SITE));
        row(g, getString(R.string.about_source), "github.com/" + UpdateCheck.REPO, v -> UpdateCheck.open(this, SOURCE));
        row(g, getString(R.string.about_releases), null, v -> UpdateCheck.open(this, SOURCE + "/releases"));
        paragraph(getString(R.string.about_firmware));
        paragraph(getString(R.string.about_trademark));
    }

    private void licenses() {
        title.setText(R.string.settings_licenses);
        paragraph(getString(R.string.licenses_body));
        LinearLayout g = group(null);
        row(g, getString(R.string.licenses_gpl), "GPL-3.0-or-later", v -> showText("LICENSE"));
        if (hasAsset("NOTICES.txt"))
            row(g, getString(R.string.licenses_notices), null, v -> showText("NOTICES.txt"));

        g = group(getString(R.string.licenses_components));
        row(g, "reims-vgpu", "GPL-2.0-or-later OR LGPL-3.0-or-later",
                v -> UpdateCheck.open(this, "https://github.com/steelbrain/reims-vgpu"));
        row(g, "metal2vulkan", "GPL-2.0-or-later OR LGPL-3.0-or-later",
                v -> UpdateCheck.open(this, "https://github.com/steelbrain/metal2vulkan"));
        row(g, "go-apfs", "Apache-2.0", v -> UpdateCheck.open(this, "https://github.com/blacktop/go-apfs"));
        row(g, "lzfse-cgo (LZFSE)", "MIT, BSD-3-Clause", v -> UpdateCheck.open(this, "https://github.com/blacktop/lzfse-cgo"));
        row(g, "go-plist", "BSD", v -> UpdateCheck.open(this, "https://github.com/blacktop/go-plist"));
        row(g, "golang-lru", "MPL-2.0", v -> UpdateCheck.open(this, "https://github.com/hashicorp/golang-lru"));
        row(g, "Go", "BSD-3-Clause", v -> UpdateCheck.open(this, "https://go.dev/LICENSE"));
        row(g, getString(R.string.licenses_robot), "CC BY 3.0",
                v -> UpdateCheck.open(this, "https://developer.android.com/distribute/marketing-tools/brand-guidelines"));
    }

    private void showText(String asset) {
        textAsset = asset;
        go(Page.TEXT);
    }

    private void text() {
        title.setText("LICENSE".equals(textAsset) ? R.string.licenses_gpl : R.string.licenses_notices);
        TextView t = label(body, reflow(readAsset(textAsset)), 13, WHITE);
        t.setTextIsSelectable(true);
    }

    /**
     * A license file's lines, broken for a terminal's 80 columns, made into paragraphs that the
     * screen breaks: a line goes on the one before it unless it is blank, or indented (a
     * paragraph's or a section's start), or the one before is blank or a part's heading
     * ("== name", scripts/build-apk.sh).
     */
    static String reflow(String text) {
        StringBuilder out = new StringBuilder();
        String before = "";
        for (String line : text.replace("\r\n", "\n").split("\n", -1)) {
            boolean joins = !before.trim().isEmpty() && !line.trim().isEmpty() && !line.startsWith(" ")
                    && !line.startsWith("\t") && !line.startsWith("==") && !before.startsWith("==");
            if (joins) out.append(' ').append(line.trim());
            else out.append(out.length() > 0 ? "\n" : "").append(line.trim());
            before = line;
        }
        return out.toString();
    }

    // ---- what the rows do ----

    private void checkUpdate() {
        if (checking) return;
        checking = true;
        if (updateDetail != null) {
            updateDetail.setText(R.string.update_checking);
            updateDetail.setTextColor(GREY);
        }
        UpdateCheck.check(this, (newer, error) -> {
            checking = false;
            if (isFinishing() || isDestroyed()) return;
            if (updateDetail != null) {
                if (error != null) {
                    updateDetail.setText(getString(R.string.update_failed, error));
                    updateDetail.setTextColor(RED);
                } else if (newer == null) {
                    updateDetail.setText(getString(R.string.update_latest, version()));
                    updateDetail.setTextColor(GREEN);
                } else {
                    updateDetail.setText(getString(R.string.update_available, newer.version));
                    updateDetail.setTextColor(GREEN);
                }
            }
            if (newer != null) UpdateCheck.offer(this, newer, false);
        });
    }

    private String gpuDriverSummary() {
        String mode = Gpu.driverMode(this);
        String label;
        if (Gpu.MODE_TURNIP.equals(mode)) label = getString(R.string.settings_gpu_turnip);
        else if (Gpu.MODE_SYSTEM.equals(mode)) label = getString(R.string.settings_gpu_system);
        else if (Gpu.MODE_CPU.equals(mode)) label = getString(R.string.settings_gpu_cpu);
        else label = getString(R.string.settings_gpu_auto);
        if (!Gpu.MODE_CPU.equals(mode)) {
            String active = Gpu.activeDriver(this);
            if (!active.isEmpty()) label = getString(R.string.settings_gpu_active, label, active);
        }
        return label;
    }

    private void chooseGpuDriver() {
        final boolean hasTurnip = Gpu.hasTurnip(this);
        final String[] modes = hasTurnip
                ? new String[] {Gpu.MODE_AUTO, Gpu.MODE_TURNIP, Gpu.MODE_SYSTEM, Gpu.MODE_CPU}
                : new String[] {Gpu.MODE_AUTO, Gpu.MODE_SYSTEM, Gpu.MODE_CPU};
        final CharSequence[] labels = hasTurnip
                ? new CharSequence[] {
                        getString(R.string.settings_gpu_auto),
                        getString(R.string.settings_gpu_turnip),
                        getString(R.string.settings_gpu_system),
                        getString(R.string.settings_gpu_cpu)}
                : new CharSequence[] {
                        getString(R.string.settings_gpu_auto),
                        getString(R.string.settings_gpu_system),
                        getString(R.string.settings_gpu_cpu)};
        String current = Gpu.driverMode(this);
        int checked = 0;
        for (int i = 0; i < modes.length; i++) {
            if (modes[i].equals(current)) {
                checked = i;
                break;
            }
        }
        new AlertDialog.Builder(this)
                .setTitle(R.string.settings_gpu_driver_title)
                .setSingleChoiceItems(labels, checked, (dialog, which) -> {
                    Gpu.setDriverMode(this, modes[which]);
                    if (gpuDriverDetail != null) {
                        gpuDriverDetail.setText(gpuDriverSummary());
                        gpuDriverDetail.setTextColor(GREY);
                    }
                    markRestartNeeded();
                    dialog.dismiss();
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    private void markRestartNeeded() {
        if (restartDetail != null) {
            restartDetail.setText(R.string.settings_gpu_restart_hint);
            restartDetail.setTextColor(GREEN);
        }
    }

    private String turnipUbwcSummary() {
        return getString(Gpu.turnipUbwc(this) ? R.string.settings_turnip_ubwc_on : R.string.settings_turnip_ubwc_off);
    }

    private void toggleTurnipUbwc() {
        Gpu.setTurnipUbwc(this, !Gpu.turnipUbwc(this));
        if (turnipUbwcDetail != null) turnipUbwcDetail.setText(turnipUbwcSummary());
        markRestartNeeded();
    }

    private String renderBoxSummary() {
        String m = Gpu.renderBoxMode(this);
        if (Gpu.RB_ON.equals(m)) return getString(R.string.settings_renderbox_on);
        if (Gpu.RB_OFF.equals(m)) return getString(R.string.settings_renderbox_off);
        return getString(R.string.settings_renderbox_auto);
    }

    private void chooseRenderBox() {
        final String[] modes = {Gpu.RB_AUTO, Gpu.RB_ON, Gpu.RB_OFF};
        final CharSequence[] labels = {
                getString(R.string.settings_renderbox_auto),
                getString(R.string.settings_renderbox_on),
                getString(R.string.settings_renderbox_off)};
        String current = Gpu.renderBoxMode(this);
        int checked = 0;
        for (int i = 0; i < modes.length; i++) {
            if (modes[i].equals(current)) {
                checked = i;
                break;
            }
        }
        new AlertDialog.Builder(this)
                .setTitle(R.string.settings_renderbox_title)
                .setSingleChoiceItems(labels, checked, (dialog, which) -> {
                    Gpu.setRenderBoxMode(this, modes[which]);
                    if (renderBoxDetail != null) renderBoxDetail.setText(renderBoxSummary());
                    markRestartNeeded();
                    dialog.dismiss();
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    private String refreshSummary() {
        int hz = Gpu.refreshHz(this);
        return hz == 0 ? getString(R.string.settings_refresh_auto) : getString(R.string.settings_refresh_hz, hz);
    }

    private void chooseRefresh() {
        final int[] rates = {0, 120, 90, 60};
        final CharSequence[] labels = {
                getString(R.string.settings_refresh_auto),
                getString(R.string.settings_refresh_hz, 120),
                getString(R.string.settings_refresh_hz, 90),
                getString(R.string.settings_refresh_hz, 60)};
        int current = Gpu.refreshHz(this);
        int checked = 0;
        for (int i = 0; i < rates.length; i++) {
            if (rates[i] == current) {
                checked = i;
                break;
            }
        }
        new AlertDialog.Builder(this)
                .setTitle(R.string.settings_refresh_title)
                .setSingleChoiceItems(labels, checked, (dialog, which) -> {
                    Gpu.setRefreshHz(this, rates[which]);
                    if (refreshDetail != null) refreshDetail.setText(refreshSummary());
                    markRestartNeeded();
                    dialog.dismiss();
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    private String transparencySummary() {
        return getString(Gpu.reduceTransparency(this)
                ? R.string.settings_reduce_transparency_on : R.string.settings_reduce_transparency_off);
    }

    private void toggleTransparency() {
        Gpu.setReduceTransparency(this, !Gpu.reduceTransparency(this));
        if (transparencyDetail != null) transparencyDetail.setText(transparencySummary());
        markRestartNeeded();
    }

    private String motionSummary() {
        return getString(Gpu.reduceMotion(this)
                ? R.string.settings_reduce_motion_on : R.string.settings_reduce_motion_off);
    }

    private void toggleMotion() {
        Gpu.setReduceMotion(this, !Gpu.reduceMotion(this));
        if (motionDetail != null) motionDetail.setText(motionSummary());
        markRestartNeeded();
    }

    private String cameraSummary() {
        if (!Gpu.cameraEnabled(this)) return getString(R.string.settings_camera_off);
        boolean granted = checkSelfPermission(android.Manifest.permission.CAMERA)
                == android.content.pm.PackageManager.PERMISSION_GRANTED;
        return getString(granted ? R.string.settings_camera_on : R.string.settings_camera_no_perm);
    }

    private void toggleCamera() {
        boolean next = !Gpu.cameraEnabled(this);
        Gpu.setCameraEnabled(this, next);
        if (next && checkSelfPermission(android.Manifest.permission.CAMERA)
                != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{android.Manifest.permission.CAMERA}, REQ_CAMERA);
        }
        if (cameraDetail != null) cameraDetail.setText(cameraSummary());
        markRestartNeeded();
    }

    @Override
    public void onRequestPermissionsResult(int req, String[] perms, int[] results) {
        super.onRequestPermissionsResult(req, perms, results);
        if (req == REQ_CAMERA && cameraDetail != null) cameraDetail.setText(cameraSummary());
    }

    private void restartIos() {
        if (restarting) return;
        restarting = true;
        if (restartDetail != null) {
            restartDetail.setText(R.string.settings_restarting);
            restartDetail.setTextColor(GREY);
        }
        new Thread(() -> {
            Kernel.shutdown();
            runOnUiThread(() -> {
                restarting = false;
                if (isFinishing() || isDestroyed()) return;
                if (restartDetail != null) {
                    restartDetail.setText(R.string.settings_restart_done);
                    restartDetail.setTextColor(GREEN);
                }
            });
        }, "restart-ios").start();
    }

    /** A new issue on GitHub, its text started with this device's facts. */
    /** The logs in an archive (LogShare), made on a thread of its own, then the share sheet. */
    private void shareLogs() {
        if (collecting) return;
        collecting = true;
        if (logsDetail != null) {
            logsDetail.setText(R.string.logs_collecting);
            logsDetail.setTextColor(GREY);
        }
        final android.content.Context app = getApplicationContext();
        new Thread(() -> {
            java.io.File zip = null;
            String error = null;
            try {
                zip = LogShare.collect(app);
            } catch (IOException | RuntimeException e) {
                error = String.valueOf(e.getMessage());
            }
            final java.io.File z = zip;
            final String err = error;
            runOnUiThread(() -> {
                collecting = false;
                if (isFinishing() || isDestroyed()) return;
                if (logsDetail != null) {
                    logsDetail.setText(z != null ? getString(R.string.settings_logs_detail) : getString(R.string.logs_failed, err));
                    logsDetail.setTextColor(z != null ? GREY : RED);
                }
                if (z != null) LogShare.share(this, z);
            });
        }, "logs").start();
    }

    private void feedback() {
        String issue = getString(R.string.feedback_template, version(), device(this));
        UpdateCheck.open(this, SOURCE + "/issues/new?body=" + Uri.encode(issue));
    }

    /** This device and app, as a Markdown list: a new issue's text, the logs' device.txt. */
    static String device(android.content.Context c) {
        StringBuilder s = new StringBuilder();
        s.append("- iDroid: ").append(UpdateCheck.currentVersion(c)).append('\n');
        s.append("- Device: ").append(Build.MANUFACTURER).append(' ').append(Build.MODEL)
                .append(" (").append(Build.DEVICE).append(")\n");
        if (Build.VERSION.SDK_INT >= 31) s.append("- SoC: ").append(Build.SOC_MANUFACTURER).append(' ').append(Build.SOC_MODEL).append('\n');
        else s.append("- Hardware: ").append(Build.HARDWARE).append('\n');
        s.append("- Android: ").append(Build.VERSION.RELEASE).append(" (API ").append(Build.VERSION.SDK_INT).append(")\n");
        s.append("- ROM: ").append(Build.DISPLAY).append('\n');
        s.append("- Kernel: ").append(Setup.kernelRelease()).append('\n');
        s.append("- Memory: ").append(Setup.bytes(Setup.totalMemory(c))).append('\n');
        Setup.CpuCheck cpu = Setup.checkCpu();
        String missing = cpu.missingRequired;
        s.append("- CPU: ").append(missing == null ? "ok" : missing.isEmpty() ? "not arm64" : "missing " + missing)
                .append(cpu.emulated == null ? "" : ", in software: " + cpu.emulated).append('\n');
        s.append("- Setup: ").append(Setup.needed(c) ? "not done" : "done")
                .append(", firmware ").append(Kernel.hasFirmware(c) ? "installed" : "not installed").append('\n');
        String activeGpu = Gpu.activeDriver(c);
        s.append("- GPU: mode=").append(Gpu.driverMode(c));
        if (!activeGpu.isEmpty()) s.append(" (active=").append(activeGpu).append(')');
        s.append(", turnip_ubwc=").append(Gpu.turnipUbwc(c) ? "on" : "off")
                .append(", renderbox=").append(Gpu.renderBoxMode(c))
                .append(", refresh=").append(Gpu.refreshHz(c) == 0 ? "auto" : Gpu.refreshHz(c) + "Hz")
                .append(", reduce_transparency=").append(Gpu.reduceTransparency(c) ? "on" : "off")
                .append(", reduce_motion=").append(Gpu.reduceMotion(c) ? "on" : "off")
                .append('\n');
        return s.toString();
    }

    private String version() {
        return UpdateCheck.currentVersion(this);
    }

    // ---- the pieces ----

    private int dp(float v) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics()));
    }

    private TextView label(LinearLayout parent, CharSequence s, float sp, int color) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(color);
        t.setLineSpacing(0, 1.15f);
        parent.addView(t);
        return t;
    }

    private void paragraph(CharSequence s) {
        TextView t = label(body, s, 14, GREY);
        t.setPadding(dp(4), dp(16), dp(4), 0);
    }

    /** A card of rows, with a heading above it if one is given. */
    private LinearLayout group(String heading) {
        if (heading != null) {
            TextView h = label(body, heading.toUpperCase(java.util.Locale.getDefault()), 13, GREY);
            h.setPadding(dp(16), dp(24), dp(16), 0);
        }
        LinearLayout g = new LinearLayout(this);
        g.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(CARD);
        bg.setCornerRadius(dp(12));
        g.setBackground(bg);
        g.setClipToOutline(true);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(heading != null ? 8 : 20);
        body.addView(g, lp);
        return g;
    }

    /** A row of a card: its label, a line under it if given (returned, to change), and a chevron. */
    private TextView row(LinearLayout group, String label, String detail, View.OnClickListener click) {
        if (group.getChildCount() > 0) {
            View line = new View(this);
            line.setBackgroundColor(LINE);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 1);
            lp.leftMargin = dp(16);
            group.addView(line, lp);
        }
        LinearLayout r = new LinearLayout(this);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setPadding(dp(16), dp(12), dp(12), dp(12));
        r.setMinimumHeight(dp(52));
        r.setBackground(ripple());
        r.setOnClickListener(click);
        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        label(texts, label, 17, WHITE);
        TextView d = detail != null ? label(texts, detail, 13, GREY) : null;
        r.addView(texts, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));
        TextView chevron = new TextView(this);
        chevron.setText("›");
        chevron.setTextSize(22);
        chevron.setTextColor(GREY);
        chevron.setPadding(dp(8), 0, 0, dp(2));
        r.addView(chevron);
        group.addView(r);
        return d;
    }

    private Drawable ripple() {
        return new RippleDrawable(android.content.res.ColorStateList.valueOf(0x33FFFFFF), null,
                new android.graphics.drawable.ColorDrawable(Color.WHITE));
    }

    private boolean hasAsset(String name) {
        try (InputStream in = getAssets().open(name)) {
            return true;
        } catch (IOException e) {
            return false;
        }
    }

    private String readAsset(String name) {
        try (InputStream in = getAssets().open(name)) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            for (int n; (n = in.read(buf)) > 0; ) out.write(buf, 0, n);
            return out.toString("UTF-8");
        } catch (IOException e) {
            return getString(R.string.licenses_missing, name);
        }
    }
}
