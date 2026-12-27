package io.github.mangi.eta.ui.app

import io.github.mangi.eta.agent.device.CalendarPermissions
import io.github.mangi.eta.agent.scheduler.ScheduledTaskHealthChecker
import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.runtime.LaunchedEffect
import io.github.mangi.eta.agent.device.BoundedRootCommandExecutor
import io.github.mangi.eta.agent.device.DeviceLocationProvider
import io.github.mangi.eta.agent.device.HarmonyContainer
import io.github.mangi.eta.agent.device.RootAccess
import io.github.mangi.eta.core.AndroidAgentLogger
import io.github.mangi.eta.ui.model.AgentSystemEnhanceAction
import io.github.mangi.eta.ui.model.LOCAL_NETWORK_PERMISSION_ITEM_ID
import io.github.mangi.eta.ui.model.PermissionHealthAction
import io.github.mangi.eta.ui.navigation.AppRoute
import io.github.mangi.eta.ui.screens.enhance.SystemEnhanceScreen
import io.github.mangi.eta.ui.screens.permissions.PermissionHealthScreen
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.nav.core.NavEntryBuilder
import top.yukonga.miuix.kmp.nav.transition.NavSwipeDirection

/** 注册权限检查和系统增强页，按权限项选择运行时请求或系统设置入口。 */
internal fun NavEntryBuilder.permissionEntries(
    swipeDismiss: NavSwipeDirection?,
    context: Context,
    uiScope: CoroutineScope,
    permissionHealth: PermissionHealthStore,
    requestLocalNetworkPermission: () -> Unit,
    requestOrOpenRuntimePermissions: (Array<String>, Boolean) -> Unit,
    pushRoute: (AppRoute) -> Unit,
    popRoute: () -> Unit,
) {
    entry<AppRoute.Permissions>(swipeDismiss = swipeDismiss) {
        LaunchedEffect(Unit) {
            permissionHealth.refreshPermissionHealth()
        }
        PermissionHealthScreen(
            state = permissionHealth.permissionHealthState,
            onAction = { action ->
                when (action) {
                    PermissionHealthAction.NavigateBack -> popRoute()
                    PermissionHealthAction.Refresh -> permissionHealth.refreshPermissionHealth()
                    is PermissionHealthAction.OpenItemAction -> {
                        if (action.itemId != "overlay") HarmonySettings.explain(context, action.itemId)
                        when (action.itemId) {
                            LOCAL_NETWORK_PERMISSION_ITEM_ID -> requestLocalNetworkPermission()
                            "calendar" -> requestOrOpenRuntimePermissions(
                                CalendarPermissions.requested,
                                CalendarPermissions.granted(context, true),
                            )
                            "microphone" -> requestOrOpenRuntimePermissions(
                                arrayOf(Manifest.permission.RECORD_AUDIO),
                                context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED,
                            )
                            "exact_alarm" -> {
                                if (!startActivityIfAvailable(context,
                                        ScheduledTaskHealthChecker.exactAlarmSettingsIntent(context))
                                ) openAppDetailsSettings(context)
                            }
                            "all_files" -> {
                                val opened = startActivityIfAvailable(context, Intent(
                                    Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                                    Uri.parse("package:${context.packageName}"),
                                )) || startActivityIfAvailable(context, Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION))
                                if (!opened) openAppDetailsSettings(context)
                            }
                            "notification_policy" -> context.startActivity(Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS))
                            "accessibility" -> {
                                runCatching {
                                    context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                                }
                            }
                            "overlay" -> {
                                OverlayPermissionSettings.open(context)
                            }
                            "background" -> {
                                if (!HarmonyContainer.active(context) && RootAccess.isGranted && Build.MANUFACTURER.lowercase() in setOf("oppo", "realme", "oneplus")) {
                                    uiScope.launch(Dispatchers.IO) {
                                        BoundedRootCommandExecutor(AndroidAgentLogger).use {
                                            it.execute(
                                                "am start --user current -n " +
                                                    "com.oplus.battery/com.oplus.powermanager.fuelgaue.PowerControlActivity " +
                                                    "--es title Eta --es pkgName io.github.mangi.eta --es drainType APP",
                                            )
                                        }
                                    }
                                } else {
                                    runCatching {
                                        context.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
                                    }
                                }
                            }
                            "app_list" -> {
                                runCatching {
                                    context.startActivity(
                                        Intent(
                                            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                            Uri.parse("package:${context.packageName}")
                                        )
                                    )
                                }
                            }
                            "location" -> {
                                when (DeviceLocationProvider.accessState(context)) {
                                    DeviceLocationProvider.AccessState.DENIED -> {
                                        requestOrOpenRuntimePermissions(
                                            arrayOf(
                                                Manifest.permission.ACCESS_COARSE_LOCATION,
                                                Manifest.permission.ACCESS_FINE_LOCATION,
                                            ),
                                            false,
                                        )
                                    }
                                    DeviceLocationProvider.AccessState.FOREGROUND_ONLY -> {
                                        runCatching {
                                            context.startActivity(
                                                Intent(
                                                    Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                                    Uri.parse("package:${context.packageName}")
                                                )
                                            )
                                        }
                                    }
                                    DeviceLocationProvider.AccessState.DISABLED -> {
                                        runCatching {
                                            context.startActivity(
                                                Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS)
                                            )
                                        }
                                    }
                                    DeviceLocationProvider.AccessState.AVAILABLE -> {
                                        permissionHealth.refreshPermissionHealth()
                                    }
                                }
                            }
                            "notification_history" -> {
                                runCatching {
                                    context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
                                }
                            }
                            "usage_access" -> {
                                runCatching {
                                    context.startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
                                }
                            }
                            "notifications" -> {
                                if (!startActivityIfAvailable(context, Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                                        .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName))) openAppDetailsSettings(context)
                            }
                            "root" -> pushRoute(AppRoute.SystemEnhance)
                        }
                    }
                }
            },
        )
    }
    entry<AppRoute.SystemEnhance>(swipeDismiss = swipeDismiss) {
        SystemEnhanceScreen(
            onAction = { action ->
                when (action) {
                    AgentSystemEnhanceAction.NavigateBack -> popRoute()
                    AgentSystemEnhanceAction.RequestRoot -> { RootAccess.request(context) }
                    AgentSystemEnhanceAction.RefreshRoot -> { RootAccess.refresh(context) }
                }
            },
        )
    }
}

private fun startActivityIfAvailable(context: Context, intent: Intent): Boolean =
    try {
        context.startActivity(intent)
        true
    } catch (_: ActivityNotFoundException) {
        false
    } catch (_: SecurityException) {
        false
    }

internal fun openAppDetailsSettings(context: Context) {
    startActivityIfAvailable(
        context,
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}")),
    )
}
