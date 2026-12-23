package uk.tinker.dashlink;

import android.app.Activity;
import android.app.AlertDialog;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.content.ComponentName;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.provider.Settings;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import java.util.ArrayList;
import java.util.List;

/** Three things to set up once, and what to show. After that this screen isn't needed. */
public final class MainActivity extends Activity implements Runnable {
    private static final String NEAR = "android.permission.BLUETOOTH_CONNECT";
    private final Handler handler = new Handler();
    private SharedPreferences prefs;
    private TextView state, help, seen;
    private Button near, read, pick, notes;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        prefs = getSharedPreferences("link", 0);
        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        int pad = (int) (24 * getResources().getDisplayMetrics().density);
        list.setPadding(pad, pad, pad, pad);
        words(list, "Dash Link", 30);
        state = words(list, "", 20);
        near = button(list, new View.OnClickListener() {
            @Override public void onClick(View v) { requestPermissions(new String[]{NEAR}, 1); }
        });
        read = button(list, new View.OnClickListener() {
            @Override public void onClick(View v) { startActivity(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)); }
        });
        help = words(list, "If that switch is greyed out: hold down the Dash Link icon, tap App info, tap the three dots at the top, then "
                + "Allow restricted settings.", 15);
        pick = button(list, new View.OnClickListener() {
            @Override public void onClick(View v) { pick(); }
        });
        notes = button(list, new View.OnClickListener() {
            @Override public void onClick(View v) {
                prefs.edit().putInt("notes", (prefs.getInt("notes", Listener.WORDS) + 1) % 3).apply();
                show();
            }
        });
        Button test = button(list, new View.OnClickListener() {
            @Override public void onClick(View v) {
                Listener l = Listener.on;
                if (l != null && l.linked()) l.test();
                else Toast.makeText(MainActivity.this, "Dash isn't linked yet", Toast.LENGTH_SHORT).show();
            }
        });
        test.setText("Send a test to Dash");
        words(list, "This app has no internet access. The next turn, the song and short messages go to Dash over Bluetooth and nowhere else.", 15);
        seen = words(list, "", 13);
        ScrollView all = new ScrollView(this);
        all.setFitsSystemWindows(true);
        all.addView(list);
        setContentView(all);
    }

    private TextView words(LinearLayout to, String s, int size) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(size);
        t.setPadding(0, 12, 0, 12);
        to.addView(t);
        return t;
    }

    private Button button(LinearLayout to, View.OnClickListener l) {
        Button b = new Button(this);
        b.setAllCaps(false);
        b.setTextSize(18);
        b.setOnClickListener(l);
        to.addView(b, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        return b;
    }

    @Override protected void onResume() {
        super.onResume();
        handler.post(this);
    }

    @Override protected void onPause() {
        handler.removeCallbacks(this);
        super.onPause();
    }

    @Override public void run() {
        show();
        handler.postDelayed(this, 1000);
    }

    private boolean near() { return Build.VERSION.SDK_INT < 31 || checkSelfPermission(NEAR) == PackageManager.PERMISSION_GRANTED; }

    private boolean reads() {
        String all = Settings.Secure.getString(getContentResolver(), "enabled_notification_listeners");
        return all != null && all.contains(new ComponentName(this, Listener.class).flattenToString());
    }

    void show() {
        boolean near = near(), reads = reads(), picked = prefs.contains("dash");
        Listener l = Listener.on;
        BluetoothAdapter a = BluetoothAdapter.getDefaultAdapter();
        state.setText(!near || !reads || !picked ? "Three things to set up, once:"
                : a == null || !a.isEnabled() ? "Turn Bluetooth on" : l != null && l.linked() ? "Linked to Dash" : "Ready. Waiting for Dash");
        this.near.setText((near ? "✓ " : "1. ") + "Allow Bluetooth");
        this.near.setEnabled(!near);
        read.setText((reads ? "✓ " : "2. ") + "Allow reading notifications");
        help.setVisibility(reads ? View.GONE : View.VISIBLE);
        pick.setText(picked ? "✓ Dash is on " + prefs.getString("name", "") : "3. Choose the phone Dash is on");
        pick.setEnabled(near);
        notes.setText("Messages: " + new String[]{"name and first words", "name only", "off"}[prefs.getInt("notes", Listener.WORDS)]);
        seen.setText(l == null || l.seen.length() == 0 ? "" : "Last from Maps:\n" + l.seen);
    }

    private void pick() {
        BluetoothAdapter a = BluetoothAdapter.getDefaultAdapter();
        final List<BluetoothDevice> found = new ArrayList<BluetoothDevice>();
        if (a != null && a.getBondedDevices() != null) found.addAll(a.getBondedDevices());
        String[] names = new String[found.size() + 1];
        for (int i = 0; i < found.size(); i++) names[i] = name(found.get(i));
        names[found.size()] = "Pair a new one…";
        new AlertDialog.Builder(this).setTitle("Which one is Dash on?").setItems(names, new DialogInterface.OnClickListener() {
            @Override public void onClick(DialogInterface d, int i) {
                if (i == found.size()) {
                    startActivity(new Intent(Settings.ACTION_BLUETOOTH_SETTINGS));
                    return;
                }
                prefs.edit().putString("dash", found.get(i).getAddress()).putString("name", name(found.get(i))).apply();
                if (Listener.on != null) Listener.on.changed();
                show();
            }
        }).show();
    }

    private static String name(BluetoothDevice d) { return d.getName() == null ? d.getAddress() : d.getName(); }
}
