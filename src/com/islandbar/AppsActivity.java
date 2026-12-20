package com.islandbar;

import android.app.Activity;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.CheckBox;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Lets the user choose which apps may show notifications on the island. Loads labels off the UI thread. */
public class AppsActivity extends Activity {

    private static final int TEXT = 0xFF15203B, SUB = 0xFF66708A, ACC = 0xFF4F7CFF;

    private static final class App { String pkg, label; Drawable icon; }

    private final List<App> apps = new ArrayList<>();
    private Set<String> blocked;
    private SharedPreferences prefs;
    private float dp;
    private BaseAdapter adapter;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        prefs = Prefs.get(this);
        dp = getResources().getDisplayMetrics().density;
        blocked = new HashSet<>(prefs.getStringSet(Prefs.BLOCKED, new HashSet<>()));
        getWindow().setStatusBarColor(0xFFEEF2FB);
        getWindow().setNavigationBarColor(0xFFEEF2FB);
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackground(new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{0xFFEAF4FF, 0xFFF1EEFF, 0xFFFDF0F7}));
        root.setOnApplyWindowInsetsListener((v, in) -> {
            v.setPadding(in.getSystemWindowInsetLeft(), in.getSystemWindowInsetTop(), in.getSystemWindowInsetRight(), in.getSystemWindowInsetBottom());
            return in;
        });
        TextView title = new TextView(this);
        title.setText("Notifications from");
        title.setTextSize(26);
        title.setTextColor(TEXT);
        title.setTypeface(Typeface.create("sans-serif-light", Typeface.NORMAL));
        title.setPadding(px(20), px(18), px(20), px(4));
        root.addView(title);
        TextView sub = new TextView(this);
        sub.setText("Ticked apps can appear on the island");
        sub.setTextSize(14);
        sub.setTextColor(SUB);
        sub.setPadding(px(20), 0, px(20), px(10));
        root.addView(sub);

        ListView list = new ListView(this);
        list.setDivider(null);
        list.setClipToPadding(false);
        list.setPadding(px(12), 0, px(12), px(24));
        adapter = new BaseAdapter() {
            @Override public int getCount() { return apps.size(); }
            @Override public Object getItem(int i) { return apps.get(i); }
            @Override public long getItemId(int i) { return i; }
            @Override public View getView(int i, View cv, ViewGroup parent) {
                Row r = cv instanceof Row ? (Row) cv : new Row();
                App a = apps.get(i);
                r.icon.setImageDrawable(a.icon);
                r.label.setText(a.label);
                r.box.setChecked(!blocked.contains(a.pkg));
                r.setOnClickListener(v -> {
                    if (!blocked.remove(a.pkg)) blocked.add(a.pkg);
                    prefs.edit().putStringSet(Prefs.BLOCKED, new HashSet<>(blocked)).apply();
                    r.box.setChecked(!blocked.contains(a.pkg));
                });
                return r;
            }
        };
        list.setAdapter(adapter);
        root.addView(list, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
        setContentView(root);

        new Thread(() -> {
            PackageManager pm = getPackageManager();
            List<ResolveInfo> ris = pm.queryIntentActivities(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0);
            List<App> out = new ArrayList<>();
            Set<String> seen = new HashSet<>();
            for (ResolveInfo ri : ris) {
                ApplicationInfo ai = ri.activityInfo.applicationInfo;
                if (ai.packageName.equals(getPackageName()) || !seen.add(ai.packageName)) continue;
                App a = new App();
                a.pkg = ai.packageName;
                a.label = String.valueOf(ri.loadLabel(pm));
                a.icon = ri.loadIcon(pm);
                out.add(a);
            }
            out.sort((x, y) -> x.label.compareToIgnoreCase(y.label));
            runOnUiThread(() -> { apps.clear(); apps.addAll(out); adapter.notifyDataSetChanged(); });
        }, "apps").start();
    }

    private int px(float v) { return Math.round(v * dp); }

    private final class Row extends LinearLayout {
        final ImageView icon = new ImageView(AppsActivity.this);
        final TextView label = new TextView(AppsActivity.this);
        final CheckBox box = new CheckBox(AppsActivity.this);

        Row() {
            super(AppsActivity.this);
            setOrientation(HORIZONTAL);
            setGravity(Gravity.CENTER_VERTICAL);
            setPadding(px(14), px(10), px(8), px(10));
            GradientDrawable bg = new GradientDrawable();
            bg.setColor(0xD9FFFFFF);
            bg.setCornerRadius(18 * dp);
            setBackground(bg);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            setLayoutParams(new android.widget.AbsListView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            addView(icon, new LayoutParams(px(36), px(36)));
            label.setTextSize(15.5f);
            label.setTextColor(TEXT);
            label.setPadding(px(14), 0, px(8), 0);
            addView(label, new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
            box.setClickable(false);
            box.setButtonTintList(android.content.res.ColorStateList.valueOf(ACC));
            addView(box);
        }
    }
}
