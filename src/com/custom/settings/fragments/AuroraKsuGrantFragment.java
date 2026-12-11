package com.custom.settings.fragments;

import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemProperties;
import android.provider.Settings;
import android.text.TextUtils;
import android.util.Log;
import android.widget.Toast;

import androidx.preference.Preference;

import com.android.internal.logging.nano.MetricsProto;
import com.android.settings.R;
import com.android.settings.SettingsPreferenceFragment;
import com.android.settings.SubSettings;
import com.android.settings.search.BaseSearchIndexProvider;
import com.android.settingslib.search.SearchIndexable;

@SearchIndexable
public class AuroraKsuGrantFragment extends SettingsPreferenceFragment {

    private static final String TAG = "AuroraKsuGrant";

    public static final String KEY_ENABLED = "aurora_ksu_grant_enabled";
    public static final String KEY_MANAGER = "aurora_ksu_manager_pkg";
    public static final String KEY_SOFT = "aurora_ksu_soft_reboot";
    public static final String KEY_GRANT_NOW = "aurora_ksu_grant_now";
    public static final String KEY_STATUS = "aurora_ksu_grant_status";

    public static final String PROP_ENABLED = "persist.sys.aurora.ksu.grant_enabled";
    public static final String PROP_ENABLED_DEBUG = "debug.aurora.ksu.grant_enabled";
    public static final String PROP_MANAGER = "persist.sys.aurora.ksu.manager_pkg";
    public static final String PROP_MANAGER_DEBUG = "debug.aurora.ksu.manager_pkg";
    public static final String PROP_SOFT = "persist.sys.aurora.ksu.soft_reboot";
    public static final String PROP_SOFT_DEBUG = "debug.aurora.ksu.soft_reboot";
    public static final String PROP_RUN = "debug.aurora.ksu.grant.run";

    private final Handler mHandler = new Handler(Looper.getMainLooper());
    private int mStatusPolls;

    @Override
    public void onCreatePreferences(Bundle savedInstanceState, String rootKey) {
        setPreferencesFromResource(R.xml.aurora_ksu_grant_settings, rootKey);

        Preference enabled = findPreference(KEY_ENABLED);
        if (enabled != null) {
            enabled.setOnPreferenceChangeListener((pref, val) -> {
                boolean on = Boolean.TRUE.equals(val);
                String s = on ? "1" : "0";
                setProp(PROP_ENABLED_DEBUG, s);
                setProp(PROP_ENABLED, s);
                return true;
            });
        }
        // Seed debug props (user Settings often cannot set persist.sys.*)
        setProp(PROP_ENABLED_DEBUG, isGrantEnabled() ? "1" : "0");
        String mgr = Settings.System.getString(getContentResolver(), KEY_MANAGER);
        if (!TextUtils.isEmpty(mgr)) {
            setProp(PROP_MANAGER_DEBUG, mgr);
            setProp("sys.aurora.ksu.manager_pkg", mgr);
        }
        int softSeed = Settings.System.getInt(getContentResolver(), KEY_SOFT, 1);
        setProp(PROP_SOFT_DEBUG, softSeed != 0 ? "1" : "0");

        Preference manager = findPreference(KEY_MANAGER);
        if (manager != null) {
            manager.setOnPreferenceClickListener(p -> {
                Intent intent = new Intent(getActivity(), SubSettings.class);
                intent.putExtra(":settings:show_fragment",
                        AuroraKsuManagerPickerSettings.class.getName());
                intent.putExtra(":settings:show_fragment_title",
                        getString(R.string.aurora_ksu_manager_picker_title));
                startActivity(intent);
                return true;
            });
        }

        Preference soft = findPreference(KEY_SOFT);
        if (soft != null) {
            soft.setOnPreferenceChangeListener((pref, val) -> {
                boolean on = Boolean.TRUE.equals(val);
                String s = on ? "1" : "0";
                setProp(PROP_SOFT_DEBUG, s);
                setProp(PROP_SOFT, s);
                return true;
            });
        }

        Preference grant = findPreference(KEY_GRANT_NOW);
        if (grant != null) {
            grant.setOnPreferenceClickListener(p -> {
                if (!isGrantEnabled()) {
                    Toast.makeText(getContext(), R.string.aurora_ksu_grant_disabled_toast,
                            Toast.LENGTH_SHORT).show();
                    return true;
                }
                String token = Long.toString(System.currentTimeMillis());
                Settings.System.putInt(getContentResolver(), "aurora_ksu_grant_pending", 1);
                // system_app may set debug_prop; persist.sys often cannot on user.
                setProp(PROP_RUN, token);
                setProp("sys.aurora.ksu.grant.run", token);
                Toast.makeText(getContext(), R.string.aurora_ksu_grant_title, Toast.LENGTH_SHORT)
                        .show();
                startStatusPoll();
                return true;
            });
        }
    }

    @Override
    public void onResume() {
        super.onResume();
        refreshManagerSummary();
        refreshStatus();
    }

    @Override
    public void onPause() {
        mHandler.removeCallbacksAndMessages(null);
        super.onPause();
    }

    private boolean isGrantEnabled() {
        int v = Settings.System.getInt(getContentResolver(), KEY_ENABLED, 1);
        return v != 0;
    }

    private void setProp(String key, String value) {
        try {
            SystemProperties.set(key, value);
        } catch (RuntimeException e) {
            Log.w(TAG, "setprop " + key, e);
        }
    }

    private void startStatusPoll() {
        mStatusPolls = 0;
        mHandler.removeCallbacksAndMessages(null);
        mHandler.post(new Runnable() {
            @Override
            public void run() {
                if (!isAdded()) {
                    return;
                }
                refreshStatus();
                mStatusPolls++;
                if (mStatusPolls < 80) {
                    mHandler.postDelayed(this, 500);
                }
            }
        });
    }

    private void refreshManagerSummary() {
        Preference p = findPreference(KEY_MANAGER);
        if (p == null) {
            return;
        }
        String pkg = Settings.System.getString(getContentResolver(), KEY_MANAGER);
        if (TextUtils.isEmpty(pkg)) {
            pkg = SystemProperties.get(PROP_MANAGER, "");
        }
        if (TextUtils.isEmpty(pkg)) {
            p.setSummary(R.string.aurora_ksu_manager_empty);
            return;
        }
        try {
            PackageManager pm = getContext().getPackageManager();
            ApplicationInfo ai = pm.getApplicationInfo(pkg, 0);
            CharSequence label = ai.loadLabel(pm);
            p.setSummary(label + "\n" + pkg);
        } catch (PackageManager.NameNotFoundException e) {
            p.setSummary(pkg);
        }
    }

    private void refreshStatus() {
        Preference st = findPreference(KEY_STATUS);
        if (st == null) {
            return;
        }
        String s = SystemProperties.get("debug.aurora.ksu.grant.status", "");
        if (s.isEmpty()) {
            s = SystemProperties.get("sys.aurora.ksu.grant.status", "idle");
        }
        st.setSummary(s);
    }

    @Override
    public int getMetricsCategory() {
        return MetricsProto.MetricsEvent.VIEW_UNKNOWN;
    }

    public static final BaseSearchIndexProvider SEARCH_INDEX_DATA_PROVIDER =
            new BaseSearchIndexProvider(R.xml.aurora_ksu_grant_settings);
}
