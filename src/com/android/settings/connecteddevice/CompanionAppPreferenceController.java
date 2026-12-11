// SPDX-License-Identifier: Apache-2.0
package com.android.settings.connecteddevice;

import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.widget.Toast;

import androidx.preference.Preference;

import com.android.settings.R;
import com.android.settings.core.BasePreferenceController;

/** Opens the selected desktop companion or its official installation instructions. */
public final class CompanionAppPreferenceController extends BasePreferenceController {
    private static final String KDE_KEY = "aurora_kde_connect";
    private static final String WINDOWS_KEY = "aurora_link_to_windows";

    public CompanionAppPreferenceController(Context context, String preferenceKey) {
        super(context, preferenceKey);
    }

    @Override
    public int getAvailabilityStatus() {
        return KDE_KEY.equals(getPreferenceKey()) || WINDOWS_KEY.equals(getPreferenceKey())
                ? AVAILABLE : UNSUPPORTED_ON_DEVICE;
    }

    @Override
    public boolean handlePreferenceTreeClick(Preference preference) {
        if (!getPreferenceKey().equals(preference.getKey())
                || getAvailabilityStatus() != AVAILABLE) {
            return false;
        }
        final boolean kde = KDE_KEY.equals(getPreferenceKey());
        final String packageName = kde ? "org.kde.kdeconnect_tp" : "com.microsoft.appmanager";
        final Intent launch = mContext.getPackageManager().getLaunchIntentForPackage(packageName);
        if (launch != null && startActivity(launch)) {
            return true;
        }

        final String page = kde ? "https://kdeconnect.kde.org/download.html"
                : "https://play.google.com/store/apps/details?id=com.microsoft.appmanager";
        final Intent download = new Intent(Intent.ACTION_VIEW, Uri.parse(page))
                .addCategory(Intent.CATEGORY_BROWSABLE);
        if (!startActivity(download)) {
            Toast.makeText(mContext, R.string.aurora_companion_unavailable, Toast.LENGTH_SHORT)
                    .show();
        }
        return true;
    }

    private boolean startActivity(Intent intent) {
        try {
            mContext.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            return true;
        } catch (ActivityNotFoundException | SecurityException e) {
            return false;
        }
    }
}
