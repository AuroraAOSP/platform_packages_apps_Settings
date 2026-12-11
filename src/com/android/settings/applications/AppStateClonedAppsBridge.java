/*
 * Copyright (C) 2022 The Android Open Source Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.android.settings.applications;

import static android.content.pm.ApplicationInfo.FLAG_INSTALLED;

import static com.android.settingslib.applications.ApplicationsState.AppEntry;
import static com.android.settingslib.applications.ApplicationsState.AppFilter;

import android.content.Context;
import android.os.UserHandle;
import android.util.Log;

import com.android.settings.Utils;
import com.android.settingslib.applications.ApplicationsState;

import java.util.List;
import java.util.Set;

/**
 * Filter to display only allowlisted apps on Cloned Apps page.
 */
public class AppStateClonedAppsBridge extends AppStateBaseBridge{

    private static final String TAG = "ClonedAppsBridge";

    private final Context mContext;
    private Set<String> mAllowedApps;
    private Set<String> mCloneProfileApps = Set.of();
    private int mCloneUserId = -1;

    public AppStateClonedAppsBridge(Context context, ApplicationsState appState,
            Callback callback) {
        super(appState, callback);
        mContext = context;
        mAllowedApps = Set.of();
    }

    @Override
    protected void loadAllExtraInfo() {
        mAllowedApps = CloneableApps.installedCandidates(mContext);
        mCloneUserId = Utils.getCloneUserId(mContext);
        mCloneProfileApps = CloneableApps.installedClones(mContext, mCloneUserId, mAllowedApps);

        final List<ApplicationsState.AppEntry> allApps = mAppSession.getAllApps();
        for (int i = 0; i < allApps.size(); i++) {
            ApplicationsState.AppEntry app = allApps.get(i);
            this.updateExtraInfo(app, app.info.packageName, app.info.uid);
        }
    }

    @Override
    protected void updateExtraInfo(AppEntry app, String pkg, int uid) {
        final int userId = UserHandle.getUserId(uid);
        app.extraInfo = userId == mCloneUserId
                ? mCloneProfileApps.contains(pkg)
                : userId == UserHandle.myUserId() && app.info.enabled
                        && (app.info.flags & FLAG_INSTALLED) != 0
                        && mAllowedApps.contains(pkg) && !mCloneProfileApps.contains(pkg);
    }

    public static final AppFilter FILTER_APPS_CLONE =
            new AppFilter() {
                @Override
                public void init() {
                }

                @Override
                public boolean filterApp(AppEntry entry) {
                    if (entry.extraInfo == null) {
                        Log.d(TAG, "[" + entry.info.packageName + "]" + " has No extra info.");
                        return false;
                    }
                    return (Boolean) entry.extraInfo;
                }
            };
}
