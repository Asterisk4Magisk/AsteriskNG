// Copyright 2026, AsteriskNG contributors
// SPDX-License-Identifier: GPL-3.0

package system

import android.app.Activity
import android.app.ActivityManager

// RecentTaskInfo.taskId is only available from API 29.
@Suppress("DEPRECATION")
internal fun Activity.setRecentTasksHidden(hidden: Boolean) {
    getSystemService(ActivityManager::class.java).appTasks
        .firstOrNull { task -> task.taskInfo?.id == taskId }
        ?.setExcludeFromRecents(hidden)
}
