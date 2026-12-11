/* Copyright (C) 2026 AuroraAOSP. SPDX-License-Identifier: Apache-2.0 */
package com.android.settings.aurora;

import static com.google.common.truth.Truth.assertThat;
import static org.junit.Assert.assertThrows;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.when;

import android.content.Context;
import android.content.pm.PackageManager;
import android.os.UserManager;
import android.provider.Settings;

import com.android.settings.core.BasePreferenceController;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;

@RunWith(RobolectricTestRunner.class)
public class AuroraTogglePreferenceControllerTest {
    private Context mContext;
    private UserManager mUsers;
    private PackageManager mPackages;

    @Before
    public void setUp() {
        mContext = spy(RuntimeEnvironment.getApplication());
        mUsers = mock(UserManager.class);
        mPackages = mock(PackageManager.class);
        doReturn(mUsers).when(mContext).getSystemService(UserManager.class);
        doReturn(mPackages).when(mContext).getPackageManager();
        for (String key : new String[] {"clock_seconds", "aurora_hide_network_activity",
                "show_rotation_suggestions", "aurora_nfc_sounds_enabled"}) {
            Settings.Secure.putString(mContext.getContentResolver(), key, null);
        }
        Settings.Global.putString(mContext.getContentResolver(), "pm_downgrade_allowed", null);
    }

    @Test
    public void unsetValues_keepPlatformDefaults() {
        assertThat(controller("show_rotation_suggestions").isChecked()).isTrue();
        assertThat(controller("aurora_nfc_sounds_enabled").isChecked()).isTrue();
        assertThat(controller("clock_seconds").isChecked()).isFalse();
        assertThat(controller("aurora_hide_network_activity").isChecked()).isFalse();
        assertThat(controller("pm_downgrade_allowed").isChecked()).isFalse();
    }

    @Test
    public void statusBarToggles_persistAndRestore_withoutSeparatePreferences() {
        for (String key : new String[] {"clock_seconds", "aurora_hide_network_activity"}) {
            assertThat(controller(key).setChecked(true)).isTrue();
            assertThat(controller(key).isChecked()).isTrue();
            assertThat(Settings.Secure.getInt(mContext.getContentResolver(), key, 0)).isEqualTo(1);
            assertThat(controller(key).setChecked(false)).isTrue();
            assertThat(controller(key).isChecked()).isFalse();
        }
    }

    @Test
    public void downgrade_rejectsNonAdminAndRestrictedUser() {
        AuroraTogglePreferenceController controller = controller("pm_downgrade_allowed");
        assertThat(controller.setChecked(true)).isFalse();
        assertThat(controller.isChecked()).isFalse();
        when(mUsers.isAdminUser()).thenReturn(true);
        when(mUsers.hasUserRestriction(UserManager.DISALLOW_INSTALL_APPS)).thenReturn(true);
        assertThat(controller.setChecked(true)).isFalse();
        when(mUsers.hasUserRestriction(UserManager.DISALLOW_INSTALL_APPS)).thenReturn(false);
        when(mUsers.hasUserRestriction(UserManager.DISALLOW_DEBUGGING_FEATURES)).thenReturn(true);
        assertThat(controller.setChecked(true)).isFalse();
    }

    @Test
    public void managedProfile_cannotWriteForegroundUserPreferences() {
        when(mUsers.isManagedProfile()).thenReturn(true);
        when(mUsers.isAdminUser()).thenReturn(true);
        for (String key : new String[] {"clock_seconds", "aurora_hide_network_activity",
                "show_rotation_suggestions", "aurora_nfc_sounds_enabled", "pm_downgrade_allowed"}) {
            assertThat(controller(key).getAvailabilityStatus()).isEqualTo(
                    BasePreferenceController.DISABLED_FOR_USER);
            assertThat(controller(key).setChecked(true)).isFalse();
        }
    }

    @Test
    public void downgrade_adminRoundTrip_usesGlobalStore() {
        when(mUsers.isAdminUser()).thenReturn(true);
        AuroraTogglePreferenceController controller = controller("pm_downgrade_allowed");
        assertThat(controller.setChecked(true)).isTrue();
        assertThat(Settings.Global.getInt(mContext.getContentResolver(),
                "pm_downgrade_allowed", 0)).isEqualTo(1);
        assertThat(controller.setChecked(false)).isTrue();
        assertThat(controller.isChecked()).isFalse();
    }

    @Test
    public void nfcCapability_isRequired_andSoundDefaultCanBeRestored() {
        AuroraTogglePreferenceController controller = controller("aurora_nfc_sounds_enabled");
        assertThat(controller.getAvailabilityStatus()).isEqualTo(
                BasePreferenceController.UNSUPPORTED_ON_DEVICE);
        assertThat(controller.setChecked(false)).isFalse();
        when(mPackages.hasSystemFeature(PackageManager.FEATURE_NFC)).thenReturn(true);
        assertThat(controller.setChecked(false)).isTrue();
        assertThat(controller.isChecked()).isFalse();
        assertThat(controller.setChecked(true)).isTrue();
        assertThat(controller.isChecked()).isTrue();
    }

    @Test
    public void unknownKey_failsExplicitly() {
        assertThrows(IllegalArgumentException.class, () -> controller("unknown"));
    }

    private AuroraTogglePreferenceController controller(String key) {
        return new AuroraTogglePreferenceController(mContext, key);
    }
}
