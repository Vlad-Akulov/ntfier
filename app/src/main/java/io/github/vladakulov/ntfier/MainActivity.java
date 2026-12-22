package io.github.vladakulov.ntfier;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Bundle;
import android.text.InputType;
import android.text.format.DateUtils;
import android.view.View;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.json.JSONArray;
import org.json.JSONObject;

public class MainActivity extends Activity {
    private static final String[] PLATFORMS = {"YouTube", "TikTok", "Instagram", "VSCO"};

    private final List<JSONObject> accounts = new ArrayList<>();
    private final ExecutorService pool = Executors.newFixedThreadPool(4);
    private SharedPreferences prefs;
    private LinearLayout list;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        prefs = getSharedPreferences("ntfier", MODE_PRIVATE);
        try {
            JSONArray saved = new JSONArray(prefs.getString("accounts", "[]"));
            for (int i = 0; i < saved.length(); i++) accounts.add(saved.getJSONObject(i));
        } catch (Exception ignored) {
            // Unreadable saved data: start with an empty list.
        }

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(16), dp(8), dp(16), dp(8));
        LinearLayout buttons = new LinearLayout(this);
        buttons.addView(button("Add account", v -> addDialog()), new LinearLayout.LayoutParams(0, -2, 1));
        buttons.addView(button("Refresh", v -> refresh()), new LinearLayout.LayoutParams(0, -2, 1));
        root.addView(buttons);
        list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        ScrollView scroll = new ScrollView(this);
        scroll.addView(list);
        root.addView(scroll);
        setContentView(root);
    }

    /** Shows the saved results at once, then checks again. */
    @Override
    protected void onResume() {
        super.onResume();
        render();
        refresh();
    }

    @Override
    protected void onDestroy() {
        pool.shutdownNow();
        super.onDestroy();
    }

    private void refresh() {
        for (JSONObject a : accounts) check(a);
    }

    private void check(JSONObject a) {
        if (a.optBoolean("checking")) return;
        put(a, "checking", true);
        render();
        String platform = a.optString("platform");
        String handle = a.optString("handle");
        pool.execute(() -> {
            long newest = 0;
            String error = "";
            try {
                newest = Fetcher.newestPost(platform, handle);
            } catch (java.io.IOException e) {
                error = "no connection";
            } catch (org.json.JSONException e) {
                error = "site changed its page";
            } catch (Exception e) {
                error = String.valueOf(e.getMessage());
            }
            long result = newest;
            String problem = error;
            runOnUiThread(() -> {
                put(a, "checking", false);
                put(a, "error", problem);
                if (result > 0) {
                    // The first successful check is the baseline, so it is not marked new.
                    if (!a.has("seen")) put(a, "seen", result);
                    put(a, "latest", result);
                    put(a, "checked", System.currentTimeMillis());
                }
                save();
                render();
            });
        });
    }

    private void render() {
        list.removeAllViews();
        if (accounts.isEmpty()) list.addView(text("Add a public account to start.", 16));
        for (JSONObject a : accounts) {
            long latest = a.optLong("latest");
            boolean fresh = latest > a.optLong("seen");
            String error = a.optString("error");

            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.VERTICAL);
            row.setPadding(0, dp(14), 0, dp(14));
            TextView title = text((fresh ? "● NEW  " : "") + a.optString("handle"), 20);
            if (fresh) {
                title.setTypeface(null, Typeface.BOLD);
                title.setTextColor(0xFF4C8DFF);
            }
            row.addView(title);
            row.addView(text(a.optString("platform") + " · "
                + (latest > 0 ? "posted " + ago(latest) : "no result yet"), 15));
            if (a.optBoolean("checking")) row.addView(text("Checking…", 13));
            else if (!error.isEmpty()) {
                row.addView(text("Couldn't check: " + error
                    + (latest > 0 ? " (last good check " + ago(a.optLong("checked")) + ")" : ""), 13));
            }
            row.setOnClickListener(v -> open(a));
            row.setOnLongClickListener(v -> {
                new AlertDialog.Builder(this)
                    .setMessage("Remove " + a.optString("handle") + "?")
                    .setPositiveButton("Remove", (d, w) -> {
                        accounts.remove(a);
                        save();
                        render();
                    })
                    .setNegativeButton("Cancel", null)
                    .show();
                return true;
            });
            list.addView(row);
        }
        if (!accounts.isEmpty()) list.addView(text("Tap to open. Hold to remove.", 12));
    }

    private void open(JSONObject a) {
        if (a.has("latest")) put(a, "seen", a.optLong("latest"));
        save();
        String url = Fetcher.profileUrl(a.optString("platform"), a.optString("handle"));
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
        } catch (android.content.ActivityNotFoundException ignored) {
            // No browser installed.
        }
        render();
    }

    private void addDialog() {
        LinearLayout form = new LinearLayout(this);
        form.setOrientation(LinearLayout.VERTICAL);
        form.setPadding(dp(20), dp(8), dp(20), 0);
        Spinner platform = new Spinner(this);
        platform.setAdapter(new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item, PLATFORMS));
        EditText handle = new EditText(this);
        handle.setHint("Handle, without @");
        handle.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        form.addView(platform);
        form.addView(handle);
        new AlertDialog.Builder(this)
            .setTitle("Add account")
            .setView(form)
            .setPositiveButton("Add", (d, w) -> {
                String name = handle.getText().toString().trim().replaceFirst("^@", "");
                // Keeps a typed value from changing which page is requested.
                if (!name.matches("[A-Za-z0-9._-]{1,60}")) {
                    android.widget.Toast.makeText(this, "Enter just the handle, not a link",
                        android.widget.Toast.LENGTH_LONG).show();
                    return;
                }
                JSONObject a = new JSONObject();
                put(a, "platform", platform.getSelectedItem().toString());
                put(a, "handle", name);
                accounts.add(a);
                save();
                check(a);
            })
            .setNegativeButton("Cancel", null)
            .show();
    }

    private void save() {
        JSONArray out = new JSONArray();
        for (JSONObject a : accounts) {
            try {
                JSONObject copy = new JSONObject(a.toString());
                copy.remove("checking");
                out.put(copy);
            } catch (org.json.JSONException ignored) {
                // Cannot happen for an object this class built.
            }
        }
        prefs.edit().putString("accounts", out.toString()).apply();
    }

    private static void put(JSONObject o, String key, Object value) {
        try {
            o.put(key, value);
        } catch (org.json.JSONException e) {
            throw new IllegalStateException(e);
        }
    }

    private static CharSequence ago(long time) {
        return DateUtils.getRelativeTimeSpanString(time, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS);
    }

    private TextView text(String value, int size) {
        TextView t = new TextView(this);
        t.setText(value);
        t.setTextSize(size);
        return t;
    }

    private Button button(String label, View.OnClickListener action) {
        Button b = new Button(this);
        b.setText(label);
        b.setOnClickListener(action);
        return b;
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
