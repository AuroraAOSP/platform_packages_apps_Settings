// SPDX-License-Identifier: Apache-2.0

package com.android.settings.applications;

import android.content.Context;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.os.UserHandle;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

/** Keep the app picker and its summary on the same eligibility policy. */
public final class CloneableApps {
    private CloneableApps() {}

    public static Set<String> installedCandidates(Context context) {
        return installedCandidates(context, UserHandle.myUserId(), 0);
    }

    static Set<String> installedClones(Context context, int userId, Set<String> candidates) {
        if (userId < 0) {
            return Set.of();
        }
        final Set<String> packages = installedCandidates(context, userId,
                PackageManager.MATCH_DISABLED_COMPONENTS);
        packages.addAll(candidates);
        packages.retainAll(context.getPackageManager().getInstalledPackagesAsUser(0, userId)
                .stream().map(info -> info.packageName).toList());
        return packages;
    }

    private static Set<String> installedCandidates(Context context, int userId, int flags) {
        final Set<String> packages = new HashSet<>(Arrays.asList(context.getResources()
                .getStringArray(com.android.internal.R.array.cloneable_apps)));
        final Intent launcher = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
        for (var result : context.getPackageManager()
                .queryIntentActivitiesAsUser(launcher, flags, userId)) {
            final ApplicationInfo info = result.activityInfo.applicationInfo;
            if (UserHandle.getUserId(info.uid) == userId
                    && (info.flags & ApplicationInfo.FLAG_SYSTEM) == 0 && !info.isInstantApp()) {
                packages.add(info.packageName);
            }
        }
        return packages;
    }
}
