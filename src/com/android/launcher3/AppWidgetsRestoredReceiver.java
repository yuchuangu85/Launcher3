package com.android.launcher3;

import static com.android.launcher3.LauncherPrefs.APP_WIDGET_IDS;
import static com.android.launcher3.LauncherPrefs.OLD_APP_WIDGET_IDS;

import android.appwidget.AppWidgetManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.util.Log;

import com.android.launcher3.backuprestore.LauncherRestoreEventLogger;
import com.android.launcher3.dagger.LauncherComponentProvider;
import com.android.launcher3.logging.FileLog;
import com.android.launcher3.logging.KnownIssuesLogger;
import com.android.launcher3.provider.RestoreStateManager;
import com.android.launcher3.util.IntArray;
import com.android.launcher3.widget.LauncherWidgetHolder;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

public class AppWidgetsRestoredReceiver extends BroadcastReceiver {

    private static final String TAG = "AppWidgetsRestoredReceiver";

    @Override
    public void onReceive(final Context context, Intent intent) {
        if (AppWidgetManager.ACTION_APPWIDGET_HOST_RESTORED.equals(intent.getAction())) {
            int hostId = intent.getIntExtra(AppWidgetManager.EXTRA_HOST_ID, 0);
            Log.d(TAG, "onReceive: Widget ID map received for host:" + hostId);
            if (hostId != LauncherWidgetHolder.APPWIDGET_HOST_ID) {
                Log.w(TAG,  "onReceive: hostId does not match Launcher."
                        + " Expected: " + LauncherWidgetHolder.APPWIDGET_HOST_ID
                        + ", Actual: " + hostId);
                return;
            }

            final int[] oldIds = intent.getIntArrayExtra(AppWidgetManager.EXTRA_APPWIDGET_OLD_IDS);
            final int[] newIds = intent.getIntArrayExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS);
            if (oldIds != null && newIds != null && oldIds.length == newIds.length) {
                LauncherPrefs.get(context).putSync(
                        OLD_APP_WIDGET_IDS.to(IntArray.wrap(oldIds).toConcatString()),
                        APP_WIDGET_IDS.to(IntArray.wrap(newIds).toConcatString()));
                FileLog.d(TAG, "onReceive: Valid Widget IDs received."
                        + " old IDs=" + Arrays.toString(oldIds)
                        + ", new IDs=" + Arrays.toString(newIds));
                final LauncherRestoreEventLogger restoreEventLogger =
                        LauncherComponentProvider.get(context).getRestoreEventLogger();
                if (hasDuplicates(oldIds) || hasDuplicates(newIds)) {
                    KnownIssuesLogger.INSTANCE.logWidgetIdMapDuplicate(restoreEventLogger);
                }
                if (!RestoreStateManager.isPending(context)) {
                    KnownIssuesLogger.INSTANCE.logWidgetIdMapLate(restoreEventLogger);
                }
            } else {
                Log.e(TAG, "onReceive: Invalid widget ids received for Launcher"
                        + ", skipping restore of widget ids."
                        + " newIds=" + Arrays.toString(newIds)
                        + ", oldIds=" + Arrays.toString(oldIds));
            }
        }
    }

    private static boolean hasDuplicates(int[] array) {
        if (array == null || array.length <= 1) {
            return false;
        }
        Set<Integer> set = new HashSet<>(array.length);
        for (int id : array) {
            if (!set.add(id)) {
                return true;
            }
        }
        return false;
    }
}