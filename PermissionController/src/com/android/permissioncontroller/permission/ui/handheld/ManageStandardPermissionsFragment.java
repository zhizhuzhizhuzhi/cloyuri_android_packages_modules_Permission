/*
 * Copyright (C) 2016 The Android Open Source Project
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
package com.android.permissioncontroller.permission.ui.handheld;

import static androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory;

import static com.android.permissioncontroller.Constants.EXTRA_SESSION_ID;
import static com.android.permissioncontroller.Constants.INVALID_SESSION_ID;
import static com.android.permissioncontroller.PermissionControllerStatsLog.PERMISSION_MANAGER_PAGE_INTERACTION;
import static com.android.permissioncontroller.PermissionControllerStatsLog.PERMISSION_MANAGER_PAGE_INTERACTION__ACTION__STANDARD_PERMISSION_GROUP_CLICKED;
import static com.android.permissioncontroller.PermissionControllerStatsLog.PERMISSION_MANAGER_PAGE_INTERACTION__ACTION__UNUSED_APPS_LEARN_MORE_CLICKED;
import static com.android.permissioncontroller.permission.ui.handheld.UtilsKt.pressBack;

import android.app.Application;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.util.Log;
import android.view.MenuItem;

import androidx.lifecycle.ViewModelProvider;
import androidx.preference.Preference;
import androidx.preference.PreferenceScreen;

import com.android.modules.utils.build.SdkLevel;
import com.android.permissioncontroller.PermissionControllerStatsLog;
import com.android.permissioncontroller.R;
import com.android.permissioncontroller.permission.data.PermGroupsPackagesUiInfoLiveData;
import com.android.permissioncontroller.permission.ui.UnusedAppsFragment;
import com.android.permissioncontroller.permission.ui.model.ManageStandardPermissionsViewModel;
import com.android.permissioncontroller.permission.utils.Utils;

/**
 * Fragment that allows the user to manage standard permissions.
 */
public final class ManageStandardPermissionsFragment extends ManagePermissionsFragment {
    private static final String SETTINGS_PACKAGE = "com.android.settings";
    private static final String SETTINGS_PERMISSION_ACTIVITY =
            "com.android.settings.security.CloyuriPermissionEntryActivity";
    private static final String EXTRA_PERMISSION_MODE = "org.cloyuri.extra.PERMISSION_MODE";
    private static final String AUTO_REVOKE_KEY = "auto_revoke_key";
    private static final String LOG_TAG = ManageStandardPermissionsFragment.class.getSimpleName();
    private ManageStandardPermissionsViewModel mViewModel;
    private long mSessionId;

    /**
     * Create a bundle with the arguments needed by this fragment
     *
     * @param sessionId The current session ID
     * @return A bundle with all of the args placed
     */
    public static Bundle createArgs(long sessionId) {
        Bundle arguments = new Bundle();
        arguments.putLong(EXTRA_SESSION_ID, sessionId);
        return arguments;
    }

    private PermGroupsPackagesUiInfoLiveData getPermGroupsLiveData() {
        return mViewModel.getAllPermGroupsUiInfo();
    }

    @Override
    public void onCreate(Bundle icicle) {
        super.onCreate(icicle);
        mSessionId = getArguments().getLong(EXTRA_SESSION_ID, INVALID_SESSION_ID);
        final Application application = getActivity().getApplication();
        mViewModel = new ViewModelProvider(this, AndroidViewModelFactory.getInstance(application))
                .get(ManageStandardPermissionsViewModel.class);
        mPermissionGroups = getPermGroupsLiveData().getValue();

        getPermGroupsLiveData().observe(this, permissionGroups -> {
            // Once we have loaded data for the first time, further loads should be staggered,
            // for performance reasons.
            getPermGroupsLiveData().setLoadStaggered(true);
            if (permissionGroups != null) {
                mPermissionGroups = permissionGroups;
                updatePermissionsUi();
            } else {
                Log.e(LOG_TAG, "ViewModel returned null data, exiting");
                getActivity().finishAfterTransition();
            }

            // If we've loaded all LiveDatas, no need to prioritize loading any particular one
            if (!getPermGroupsLiveData().isStale()) {
                getPermGroupsLiveData().setFirstLoadGroup(null);
            }
        });

        mViewModel.getNumAutoRevoked().observe(this, show -> updatePermissionsUi());
    }

    @Override
    public void onStart() {
        super.onStart();

        getActivity().setTitle(R.string.cloyuri_permission_center);
    }

    @Override
    public boolean onOptionsItemSelected(MenuItem item) {
        switch (item.getItemId()) {
            case android.R.id.home:
                pressBack(this);
                return true;
        }
        return super.onOptionsItemSelected(item);
    }

    @Override
    protected PreferenceScreen updatePermissionsUi() {
        PreferenceScreen screen = super.updatePermissionsUi();
        if (screen == null) {
            return null;
        }

        Integer numAutoRevoked = mViewModel.getNumAutoRevoked().getValue();

        Preference autoRevokePreference = screen.findPreference(AUTO_REVOKE_KEY);
        if (numAutoRevoked != null && numAutoRevoked != 0) {
            if (autoRevokePreference == null) {
                if (SdkLevel.isAtLeastS()) {
                    autoRevokePreference = createAutoRevokeFooterPreferenceForSPlus();
                } else {
                    autoRevokePreference = createAutoRevokeFooterPreferenceForR();
                }
                autoRevokePreference.setKey(AUTO_REVOKE_KEY);
                screen.addPreference(autoRevokePreference);
            }
        } else if (numAutoRevoked != null && autoRevokePreference != null) {
            screen.removePreference(autoRevokePreference);
        }

        return screen;
    }

    @Override
    protected void addPermissionPreferences(PreferenceScreen screen) {
        Context context = screen.getContext();
        Intent settings = new Intent().setClassName(SETTINGS_PACKAGE, SETTINGS_PERMISSION_ACTIVITY);
        if (context.getPackageManager().resolveActivity(settings, 0) == null) {
            return;
        }
        addPermission(screen, settings, "sensors", R.string.cloyuri_permission_sensors,
                R.drawable.ic_android_security_privacy);
        addPermission(screen, settings, "app_list", R.string.cloyuri_permission_app_list,
                R.drawable.ic_apps_24dp);
        addPermission(screen, settings, "clipboard", R.string.cloyuri_permission_clipboard,
                R.drawable.ic_android_security_privacy);
    }

    private void addPermission(PreferenceScreen screen, Intent settings, String mode, int title,
            int icon) {
        Context context = screen.getContext();
        Intent destination = new Intent(settings).putExtra(EXTRA_PERMISSION_MODE, mode);
        Preference preference = new FixedSizeIconPreference(context);
        preference.setKey("org.cloyuri.permission." + mode);
        preference.setTitle(title);
        preference.setIcon(Utils.applyTint(context, icon, android.R.attr.colorControlNormal));
        preference.setPersistent(false);
        preference.setOnPreferenceClickListener(clicked -> {
            try {
                startActivity(destination);
            } catch (ActivityNotFoundException e) {
                Log.w(LOG_TAG, "Permission settings are unavailable", e);
            }
            return true;
        });
        screen.addPreference(preference);
    }

    private PermissionFooterPreference createAutoRevokeFooterPreferenceForSPlus() {
        PermissionFooterPreference autoRevokePreference =
                new PermissionFooterPreference(getContext());
        autoRevokePreference.setSummary(R.string.auto_revoked_apps_page_summary);
        autoRevokePreference.setLearnMoreAction(view -> {
            PermissionControllerStatsLog.write(
                    PERMISSION_MANAGER_PAGE_INTERACTION,
                    mSessionId,
                    PERMISSION_MANAGER_PAGE_INTERACTION__ACTION__UNUSED_APPS_LEARN_MORE_CLICKED,
                    null
            );
            mViewModel.showAutoRevoke(this, UnusedAppsFragment.createArgs(
                            getArguments().getLong(EXTRA_SESSION_ID, INVALID_SESSION_ID)));
            });
        return autoRevokePreference;
    }

    private Preference createAutoRevokeFooterPreferenceForR() {
        Preference autoRevokePreference = new FixedSizeIconPreference(
                getPreferenceManager().getContext(), true, true);
        autoRevokePreference.setOrder(-1);
        autoRevokePreference.setSingleLineTitle(false);
        autoRevokePreference.setIcon(R.drawable.ic_info_outline_accent);
        autoRevokePreference.setTitle(R.string.auto_revoke_permission_notification_title);
        autoRevokePreference.setSummary(R.string.auto_revoke_setting_subtitle);
        autoRevokePreference.setOnPreferenceClickListener(preference -> {
            PermissionControllerStatsLog.write(
                    PERMISSION_MANAGER_PAGE_INTERACTION,
                    mSessionId,
                    PERMISSION_MANAGER_PAGE_INTERACTION__ACTION__UNUSED_APPS_LEARN_MORE_CLICKED,
                    null
            );
            mViewModel.showAutoRevoke(this, UnusedAppsFragment.createArgs(
                    getArguments().getLong(EXTRA_SESSION_ID, INVALID_SESSION_ID)));
            return true;
        });
        return autoRevokePreference;
    }

    @Override
    public void showPermissionApps(String permissionGroupName) {
        PermissionControllerStatsLog.write(
                PERMISSION_MANAGER_PAGE_INTERACTION,
                mSessionId,
                PERMISSION_MANAGER_PAGE_INTERACTION__ACTION__STANDARD_PERMISSION_GROUP_CLICKED,
                permissionGroupName
        );
        // If we return to this page within a reasonable time, prioritize loading data from the
        // permission group whose page we are going to, as that is group most likely to have changed
        getPermGroupsLiveData().setFirstLoadGroup(permissionGroupName);
        mViewModel.showPermissionApps(this, PermissionAppsFragment.createArgs(
                permissionGroupName, getArguments().getLong(EXTRA_SESSION_ID)));
    }
}
