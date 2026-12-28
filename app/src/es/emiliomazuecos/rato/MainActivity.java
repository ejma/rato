package es.emiliomazuecos.rato;

import android.Manifest;
import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Insets;
import android.graphics.drawable.Drawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.util.Base64;
import android.util.Log;
import android.view.View;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.webkit.JavascriptInterface;
import android.webkit.ValueCallback;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;
import java.io.ByteArrayOutputStream;
import java.time.LocalDate;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.json.JSONObject;

public class MainActivity extends Activity {
    private final ExecutorService work = Executors.newSingleThreadExecutor();
    private WebView web;
    private volatile String view = "";
    private volatile int top, bottom;

    private boolean dark() {
        return (getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
    }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        web = new WebView(this);
        web.setBackgroundColor(dark() ? 0xFF151C21 : 0xFFFFFFFF);
        web.setOverScrollMode(View.OVER_SCROLL_NEVER);
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setAllowFileAccess(false);
        s.setAllowContentAccess(false);
        s.setBlockNetworkLoads(true);
        web.setWebViewClient(new WebViewClient() {
            @Override public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) { return true; }
        });
        web.addJavascriptInterface(new Bridge(), "App");
        final FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(dark() ? 0xFF151C21 : 0xFFFFFFFF);
        root.addView(web, new FrameLayout.LayoutParams(-1, -1));
        setContentView(root);
        if (Build.VERSION.SDK_INT >= 30) edgeToEdge(root);
        web.loadUrl("file:///android_asset/index.html");
        Notifier.scheduleJob(this);
    }

    private void edgeToEdge(final FrameLayout root) {
        getWindow().setDecorFitsSystemWindows(false);
        getWindow().setStatusBarColor(Color.TRANSPARENT);
        getWindow().setNavigationBarColor(Color.TRANSPARENT);
        int light = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS | (dark() ? 0 : WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS);
        WindowInsetsController ic = getWindow().getInsetsController();
        if (ic != null) ic.setSystemBarsAppearance(light, WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS | WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS);
        root.setOnApplyWindowInsetsListener(new View.OnApplyWindowInsetsListener() {
            @Override public WindowInsets onApplyWindowInsets(View v, WindowInsets w) {
                Insets bars = w.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
                int ime = w.getInsets(WindowInsets.Type.ime()).bottom;
                root.setPadding(bars.left, 0, bars.right, ime);
                float k = getResources().getDisplayMetrics().density;
                top = Math.round(bars.top / k);
                bottom = ime > 0 ? 0 : Math.round(bars.bottom / k);
                js("window.rato&&rato.insets(" + top + "," + bottom + ")");
                return WindowInsets.CONSUMED;
            }
        });
    }

    @Override protected void onResume() { super.onResume(); refresh(); }
    @Override protected void onDestroy() { work.shutdown(); web.destroy(); super.onDestroy(); }
    @Override public void onRequestPermissionsResult(int code, String[] p, int[] r) { refresh(); }

    @Override public void onBackPressed() {
        web.evaluateJavascript("!!(window.rato&&rato.back())", new ValueCallback<String>() {
            @Override public void onReceiveValue(String v) { if (!"true".equals(v)) finish(); }
        });
    }

    private void js(final String code) {
        runOnUiThread(new Runnable() { @Override public void run() { if (!isDestroyed()) web.evaluateJavascript(code, null); } });
    }

    private void publish() throws Exception { view = Store.view(this); js("window.rato&&rato.onState()"); }

    private void refresh() {
        if (work.isShutdown()) return;
        work.execute(new Runnable() {
            @Override public void run() {
                try {
                    if (view.isEmpty()) publish(); // primero lo guardado, para no esperar
                    Notifier.run(getApplicationContext(), true);
                    publish();
                } catch (Exception e) { Log.e("Rato", "refresh", e); }
            }
        });
    }

    private void open(String action) {
        Uri me = Uri.parse("package:" + getPackageName());
        try { startActivity(new Intent(action, me)); }
        catch (ActivityNotFoundException e) {
            try { startActivity(new Intent(action)); } catch (ActivityNotFoundException e2) { startActivity(new Intent(Settings.ACTION_SETTINGS)); }
        }
    }

    /** Lo único que la interfaz puede pedirle al móvil. */
    public final class Bridge {
        @JavascriptInterface public String state() { return view; }
        @JavascriptInterface public String version() {
            try { return getPackageManager().getPackageInfo(getPackageName(), 0).versionName; }
            catch (PackageManager.NameNotFoundException e) { return ""; }
        }
        @JavascriptInterface public boolean dark() { return MainActivity.this.dark(); }
        @JavascriptInterface public String insets() { return top + "," + bottom; }
        @JavascriptInterface public void refresh() { MainActivity.this.refresh(); }

        @JavascriptInterface public void openUsageAccess() {
            runOnUiThread(new Runnable() { @Override public void run() { open(Settings.ACTION_USAGE_ACCESS_SETTINGS); } });
        }
        @JavascriptInterface public void openAppInfo() {
            runOnUiThread(new Runnable() { @Override public void run() { open(Settings.ACTION_APPLICATION_DETAILS_SETTINGS); } });
        }

        @JavascriptInterface public void saveGoal(final String json) {
            change(new Change() { @Override public void apply(JSONObject st) throws Exception {
                Core.saveGoal(st, new JSONObject(json), LocalDate.now(), "g" + System.currentTimeMillis());
            } });
        }
        @JavascriptInterface public void deleteGoal(final String id) {
            change(new Change() { @Override public void apply(JSONObject st) throws Exception { Core.deleteGoal(st, id); } });
        }
        @JavascriptInterface public void setNotify(final boolean on) {
            change(new Change() { @Override public void apply(JSONObject st) throws Exception { st.put("notify", on); } });
            if (!on || Notifier.allowed(MainActivity.this)) return;
            runOnUiThread(new Runnable() { @Override public void run() {
                if (Build.VERSION.SDK_INT >= 33 && (!asked() || shouldShowRequestPermissionRationale(Manifest.permission.POST_NOTIFICATIONS))) {
                    getPreferences(MODE_PRIVATE).edit().putBoolean("asked", true).apply();
                    requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 1);
                } else {
                    startActivity(new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, getPackageName()));
                }
            } });
        }

        @JavascriptInterface public String icon(String pkg) {
            try {
                Drawable d = getPackageManager().getApplicationIcon(pkg);
                int n = 120;
                Bitmap bm = Bitmap.createBitmap(n, n, Bitmap.Config.ARGB_8888);
                d.setBounds(0, 0, n, n);
                d.draw(new Canvas(bm));
                ByteArrayOutputStream o = new ByteArrayOutputStream();
                bm.compress(Bitmap.CompressFormat.PNG, 100, o);
                return "data:image/png;base64," + Base64.encodeToString(o.toByteArray(), Base64.NO_WRAP);
            } catch (PackageManager.NameNotFoundException e) { return ""; }
        }
    }

    private boolean asked() { return getPreferences(MODE_PRIVATE).getBoolean("asked", false); }

    private interface Change { void apply(JSONObject st) throws Exception; }

    private void change(final Change c) {
        work.execute(new Runnable() { @Override public void run() {
            try {
                synchronized (Store.class) {
                    c.apply(Store.state(MainActivity.this));
                    Store.save(MainActivity.this);
                }
                publish();
                Notifier.run(getApplicationContext(), false);
            } catch (Exception e) { Log.e("Rato", "change", e); }
        } });
    }
}
