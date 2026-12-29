package com.sknasim.bornoboard;

import android.app.Activity;
import android.app.PendingIntent;
import android.content.Intent;
import android.content.pm.PackageInstaller;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;

/** Checks GitHub for a newer release and installs it. This is the only code that uses the internet. */
public class UpdateActivity extends Activity {
    private static final String LATEST = "https://api.github.com/repos/sknasim1502/borno-board/releases/latest";
    private static final String RESULT = "com.sknasim.bornoboard.INSTALL_RESULT";

    private TextView status;
    private Button button;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setFitsSystemWindows(true);
        box.setPadding(48, 48, 48, 48);
        status = new TextView(this);
        status.setTextSize(18);
        status.setText("এখনকার ভার্সন: " + installedName());
        box.addView(status);
        button = new Button(this);
        button.setText("আপডেট খুঁজুন");
        button.setOnClickListener(v -> start());
        box.addView(button);
        setContentView(box);
    }

    private String installedName() {
        try {
            return getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
        } catch (Exception e) {
            return "?";
        }
    }

    private long installedCode() throws Exception {
        return getPackageManager().getPackageInfo(getPackageName(), 0).versionCode;
    }

    private void start() {
        if (!getPackageManager().canRequestPackageInstalls()) {
            say("Borno Board কে install করার অনুমতি দিন, তারপর আবার চাপুন");
            startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    Uri.parse("package:" + getPackageName())));
            return;
        }
        button.setEnabled(false);
        say("খুঁজছি…");
        new Thread(() -> {
            try {
                update();
            } catch (Exception e) {
                done("আপডেট হলো না। ইন্টারনেট দেখে আবার চাপুন।\n(" + e.getMessage() + ")");
            }
        }).start();
    }

    /** Release tags look like v105, where the number is the versionCode. */
    private void update() throws Exception {
        ByteArrayOutputStream text = new ByteArrayOutputStream();
        try (InputStream in = open(LATEST)) {
            copy(in, text);
        }
        JSONObject release = new JSONObject(text.toString("UTF-8"));
        long latest = Long.parseLong(release.getString("tag_name").substring(1));
        if (latest <= installedCode()) {
            done("আপনার কাছে নতুন ভার্সনই আছে ✓");
            return;
        }
        String apk = null;
        JSONArray assets = release.getJSONArray("assets");
        for (int i = 0; i < assets.length(); i++) {
            JSONObject a = assets.getJSONObject(i);
            if (a.getString("name").equals("BornoBoard.apk")) apk = a.getString("browser_download_url");
        }
        if (apk == null) throw new IOException("APK নেই");
        say("নতুন আপডেট নামছে…");

        PackageInstaller installer = getPackageManager().getPackageInstaller();
        PackageInstaller.SessionParams params =
                new PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL);
        params.setAppPackageName(getPackageName());
        int id = installer.createSession(params);
        try (PackageInstaller.Session session = installer.openSession(id)) {
            try (InputStream in = open(apk); OutputStream out = session.openWrite("apk", 0, -1)) {
                copy(in, out);
                session.fsync(out);
            }
            Intent result = new Intent(this, UpdateActivity.class).setAction(RESULT);
            // 0x02000000 is FLAG_MUTABLE: the system adds the install status to this intent.
            int flags = PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 31 ? 0x02000000 : 0);
            session.commit(PendingIntent.getActivity(this, 0, result, flags).getIntentSender());
        } catch (Exception e) {
            installer.abandonSession(id);
            throw e;
        }
    }

    @Override protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        if (!RESULT.equals(intent.getAction())) return;
        int code = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE);
        if (code == PackageInstaller.STATUS_PENDING_USER_ACTION) {
            Intent confirm = intent.getParcelableExtra(Intent.EXTRA_INTENT);
            say("Install/Update চাপুন");
            button.setEnabled(true);
            startActivity(confirm);
        } else if (code != PackageInstaller.STATUS_SUCCESS) {
            done("Install হলো না: " + intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE));
        }
    }

    private static InputStream open(String address) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(address).openConnection();
        c.setConnectTimeout(15000);
        c.setReadTimeout(30000);
        c.setRequestProperty("User-Agent", "BornoBoard");
        if (c.getResponseCode() != 200) throw new IOException("সার্ভার " + c.getResponseCode());
        return c.getInputStream();
    }

    private static void copy(InputStream in, OutputStream out) throws IOException {
        byte[] block = new byte[65536];
        for (int n; (n = in.read(block)) > 0; ) out.write(block, 0, n);
    }

    private void say(String message) { runOnUiThread(() -> status.setText(message)); }

    private void done(String message) {
        runOnUiThread(() -> {
            status.setText(message);
            button.setEnabled(true);
        });
    }
}
