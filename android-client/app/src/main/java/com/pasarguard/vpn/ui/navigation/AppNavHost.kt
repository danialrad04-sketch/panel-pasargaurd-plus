package com.pasarguard.vpn.ui.navigation

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.BoundsTransform
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.tween
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import com.pasarguard.vpn.ui.theme.MotionSpec
import com.pasarguard.vpn.ui.theme.rememberReduceMotion
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CardMembership
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import com.pasarguard.vpn.ui.components.DockLayout
import androidx.compose.ui.Modifier
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.pasarguard.vpn.R
import com.pasarguard.vpn.ui.components.DockDestination
import com.pasarguard.vpn.ui.components.FloatingPillBottomDock
import com.pasarguard.vpn.ui.screens.account.AccountScreen
import com.pasarguard.vpn.ui.screens.billing.CheckoutScreen
import com.pasarguard.vpn.ui.screens.billing.OrdersScreen
import com.pasarguard.vpn.ui.screens.billing.PlansScreen
import com.pasarguard.vpn.ui.screens.diagnostics.DiagnosticsScreen
import com.pasarguard.vpn.ui.screens.home.HomeScreen
import com.pasarguard.vpn.ui.screens.login.LoginScreen
import com.pasarguard.vpn.ui.screens.onboarding.OnboardingScreen
import com.pasarguard.vpn.ui.screens.profiles.ProfilesScreen
import com.pasarguard.vpn.ui.components.ServerChoiceScreen
import com.pasarguard.vpn.ui.screens.servers.ServersScreen
import com.pasarguard.vpn.ui.screens.settings.LogsScreen
import com.pasarguard.vpn.ui.screens.settings.RoutingRulesScreen
import com.pasarguard.vpn.ui.screens.settings.SettingsScreen
import com.pasarguard.vpn.ui.screens.settings.SplitTunnelScreen
import com.pasarguard.vpn.ui.screens.stats.StatisticsScreen
import com.pasarguard.vpn.ui.screens.subscription.SubscriptionScreen

import com.pasarguard.vpn.data.repository.SupportDiagnostic
import com.pasarguard.vpn.ui.screens.support.ServiceStatusHost
import com.pasarguard.vpn.ui.screens.support.ServiceStatusScreen
import com.pasarguard.vpn.ui.screens.support.SupportScreen

object Routes {
    const val SUPPORT = "support"
    const val SUPPORT_THREAD = "support_thread/{threadId}"
    fun supportThread(id: String) = "support_thread/$id"
    const val SUPPORT_CONTEXT = "support_context/{network}/{failure}"
    const val SUPPORT_ORDER = "support_order/{orderId}"
    const val SERVICE_STATUS = "service_status"
    const val ONBOARDING = "onboarding"
    const val LOGIN = "login"
    const val ACCOUNT = "account"
    const val HOME = "home"
    const val SERVERS = "servers"
    const val ROUTE_LIST = "route_list/{community}"
    const val SUBSCRIPTION = "subscription"
    const val RENEWAL = "renewal"
    const val CHECKOUT_PLAN = "checkout_plan/{planId}"
    const val CHECKOUT_ORDER = "checkout_order/{orderId}?gatewayReturn={gatewayReturn}"
    const val ORDERS = "orders"
    const val SETTINGS = "settings"
    const val SPLIT_TUNNEL = "split_tunnel"
    const val DIAGNOSTICS = "diagnostics"
    const val ROUTING_RULES = "routing_rules"
    const val PROFILES = "profiles"
    const val STATISTICS = "statistics"
    const val LOGS = "logs"

    fun checkoutForPlan(planId: String): String = "checkout_plan/$planId"
    fun checkoutForOrder(orderId: String, gatewayReturn: Boolean = false): String =
        "checkout_order/$orderId" + if (gatewayReturn) "?gatewayReturn=true" else ""
}

private val LocalPlanVisibility = staticCompositionLocalOf<AnimatedVisibilityScope?> { null }

@OptIn(ExperimentalSharedTransitionApi::class)
private val LocalPlanScene = staticCompositionLocalOf<SharedTransitionScope?> { null }

// Only screens with a unique, corresponding plan participate. Restored orders
// and direct deep links keep normal navigation when no source card is present.
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
internal fun Modifier.crystalShared(key: String): Modifier {
    if (rememberReduceMotion()) return this
    val scene = LocalPlanScene.current ?: return this
    val visibility = LocalPlanVisibility.current ?: return this
    return with(scene) {
        this@crystalShared.sharedBounds(
            rememberSharedContentState(key), visibility,
            boundsTransform = BoundsTransform { _, _ -> MotionSpec.standardTween() }
        )
    }
}

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
private fun CrystalDockLayout(content: @Composable (Modifier) -> Unit) {
    SharedTransitionLayout(Modifier.fillMaxSize()) {
        CompositionLocalProvider(LocalPlanScene provides this) { DockLayout(content) }
    }
}

@Composable
fun AppNavHost(
    startDestination: String,
    prefilledSubscriptionUrl: String?,
    paymentCallbackTimestamp: Long,
    paymentCallbackOrderId: String? = null,
    onConsumePaymentCallback: () -> Unit = {},
    toggleVpnTrigger: Long = 0L,
    openRouteTarget: String? = null,
    onConsumePrefilledUrl: () -> Unit,
    onConsumeToggleVpn: () -> Unit = {},
    onConsumeOpenRoute: () -> Unit = {},
    onCompleteOnboarding: () -> Unit
) {
    val navController = rememberNavController()
    val forward = if (LocalLayoutDirection.current == LayoutDirection.Rtl) -1 else 1
    val reduced = rememberReduceMotion()
    val fadeDuration = if (reduced) 0 else MotionSpec.FAST_MS
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route

    ServiceStatusHost(onOpenStatus = { navController.navigate(Routes.SERVICE_STATUS) { launchSingleTop = true } }) {
        val dockDestinations = listOf(
            DockDestination(Routes.HOME, R.string.nav_home, Icons.Rounded.Home),
            DockDestination(Routes.SERVERS, R.string.nav_servers, Icons.Rounded.Dns),
            DockDestination(Routes.SUBSCRIPTION, R.string.nav_subscription, Icons.Rounded.CardMembership),
            DockDestination(Routes.SETTINGS, R.string.nav_settings, Icons.Rounded.Settings)
        )
        val mainRoutes = dockDestinations.map { it.route }.toSet()

        LaunchedEffect(paymentCallbackTimestamp) {
            if (paymentCallbackTimestamp <= 0L) return@LaunchedEffect
            if (paymentCallbackOrderId != null) {
                navController.navigate(Routes.checkoutForOrder(paymentCallbackOrderId, gatewayReturn = true)) {
                    launchSingleTop = true
                }
            } else if (currentRoute != Routes.ORDERS) {
                navController.navigate(Routes.ORDERS) { launchSingleTop = true }
            }
            onConsumePaymentCallback()
        }

        LaunchedEffect(openRouteTarget) {
            if (!openRouteTarget.isNullOrBlank()) {
                navController.navigate(openRouteTarget) { launchSingleTop = true }
                onConsumeOpenRoute()
            }
        }

        LaunchedEffect(prefilledSubscriptionUrl) {
            if (!prefilledSubscriptionUrl.isNullOrBlank() && currentRoute != Routes.LOGIN) {
                navController.navigate(Routes.LOGIN) { launchSingleTop = true }
            }
        }

        CrystalDockLayout { dockModifier ->
            NavHost(
                navController = navController,
                startDestination = startDestination,
                modifier = Modifier.fillMaxSize(),
                enterTransition = {
                    val fade = fadeIn(tween(fadeDuration))
                    when {
                        reduced -> fade
                        targetState.destination.route in mainRoutes ->
                            fade + scaleIn(MotionSpec.standardTween(), initialScale = .974f)
                        else -> fade + slideInHorizontally(MotionSpec.standardTween()) { forward * it / 7 }
                    }
                },
                exitTransition = {
                    val fade = fadeOut(tween(fadeDuration))
                    if (reduced) fade else fade + scaleOut(tween(fadeDuration), targetScale = .985f)
                },
                popEnterTransition = {
                    val fade = fadeIn(tween(fadeDuration))
                    if (reduced) fade else fade + scaleIn(MotionSpec.standardTween(), initialScale = .975f)
                },
                popExitTransition = {
                    val fade = fadeOut(tween(fadeDuration))
                    if (reduced || initialState.destination.route in mainRoutes) fade
                    else fade + slideOutHorizontally(tween(fadeDuration)) { forward * it / 7 }
                }
            ) {
                composable(Routes.ONBOARDING) {
                    OnboardingScreen(
                        onFinished = {
                            onCompleteOnboarding()
                            navController.navigate(Routes.LOGIN) {
                                popUpTo(Routes.ONBOARDING) { inclusive = true }
                            }
                        }
                    )
                }

                composable(Routes.LOGIN) {
                    LoginScreen(
                        prefilledSubscriptionUrl = prefilledSubscriptionUrl,
                        onBuySubscription = { navController.navigate(Routes.RENEWAL) { launchSingleTop = true } },
                        onOpenAccount = { navController.navigate(Routes.ACCOUNT) { launchSingleTop = true } },
                        onTrackPurchase = { navController.navigate(Routes.ORDERS) { launchSingleTop = true } },
                        onLoginSuccess = {
                            onConsumePrefilledUrl()
                            navController.navigate(Routes.HOME) {
                                popUpTo(0) { inclusive = true }
                            }
                        }
                    )
                }

                composable(Routes.HOME) {
                    HomeScreen(
                        onOpenServers = { navController.navigate(Routes.SERVERS) { launchSingleTop = true } },
                        onOpenRenewal = { navController.navigate(Routes.RENEWAL) { launchSingleTop = true } },
                        onOpenDiagnostics = { navController.navigate(Routes.DIAGNOSTICS) { launchSingleTop = true } },
                        onOpenProfiles = { navController.navigate(Routes.PROFILES) { launchSingleTop = true } },
                        onImportSubscription = { navController.navigate(Routes.LOGIN) { launchSingleTop = true } },
                        onOpenStatistics = { navController.navigate(Routes.STATISTICS) { launchSingleTop = true } },
                        toggleVpnTrigger = toggleVpnTrigger,
                        onConsumeToggleVpn = onConsumeToggleVpn
                    )
                }

                composable(Routes.SERVERS) {
                    ServerChoiceScreen(
                        onPlans = { navController.navigate(Routes.RENEWAL) { launchSingleTop = true } },
                        onPersonal = { navController.navigate("route_list/false") { launchSingleTop = true } },
                        onFree = { navController.navigate("route_list/true") { launchSingleTop = true } },
                        onImport = { navController.navigate(Routes.LOGIN) { launchSingleTop = true } }
                    )
                }

                composable(Routes.ROUTE_LIST,
                    arguments = listOf(navArgument("community") { type = NavType.BoolType })
                ) { entry ->
                    ServersScreen(
                        community = entry.arguments?.getBoolean("community") == true,
                        onBack = { navController.popBackStack() },
                        onServerChosen = {
                            navController.navigate(Routes.HOME) {
                                popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                                launchSingleTop = true
                                restoreState = true
                            }
                        }
                    )
                }

                composable(Routes.SUBSCRIPTION) {
                    SubscriptionScreen(
                        onOpenAccount = { navController.navigate(Routes.ACCOUNT) { launchSingleTop = true } },
                        onOpenRenewal = { navController.navigate(Routes.RENEWAL) { launchSingleTop = true } },
                        onOpenOrders = { navController.navigate(Routes.ORDERS) { launchSingleTop = true } }
                    )
                }

                composable(Routes.SUPPORT) {
                    SupportScreen(onBack = { navController.popBackStack() },
                        onAccount = { navController.navigate(Routes.ACCOUNT) { launchSingleTop = true } })
                }
                composable(Routes.SUPPORT_THREAD) { entry ->
                    val id = entry.arguments?.getString("threadId")?.takeIf { it.matches(Regex("[a-f0-9]{32}")) }
                    SupportScreen(onBack = { navController.popBackStack() },
                        onAccount = { navController.navigate(Routes.ACCOUNT) { launchSingleTop = true } },
                        initialThread = id)
                }
                composable(Routes.SUPPORT_CONTEXT) { entry ->
                    val network = entry.arguments?.getString("network")?.takeIf {
                        it in setOf("wifi", "cellular", "other", "offline")
                    } ?: "other"
                    val failure = entry.arguments?.getString("failure")?.takeIf {
                        it in setOf("dns", "network", "subscription", "server")
                    } ?: "unknown"
                    SupportScreen(onBack = { navController.popBackStack() },
                        onAccount = { navController.navigate(Routes.ACCOUNT) { launchSingleTop = true } },
                        diagnostic = SupportDiagnostic(network, failure))
                }
                composable(Routes.SUPPORT_ORDER) { entry ->
                    SupportScreen(onBack = { navController.popBackStack() },
                        onAccount = { navController.navigate(Routes.ACCOUNT) { launchSingleTop = true } },
                        suggestionOrder = entry.arguments?.getString("orderId")?.takeIf { it.matches(Regex("[a-f0-9]{32}")) })
                }
                composable(Routes.SERVICE_STATUS) {
                    ServiceStatusScreen(onBack = { navController.popBackStack() }, onAction = { action ->
                        val target = when (action) {
                            "renew" -> Routes.RENEWAL
                            "support" -> Routes.SUPPORT
                            "servers" -> Routes.SERVERS
                            else -> null
                        }
                        if (target != null) navController.navigate(target) { launchSingleTop = true }
                    })
                }

                composable(Routes.ACCOUNT) {
                    AccountScreen(
                        onBack = { navController.popBackStack() },
                        onPlans = { navController.navigate(Routes.RENEWAL) },
                        onSupport = { navController.navigate(Routes.SUPPORT) { launchSingleTop = true } },
                        onServiceStatus = { navController.navigate(Routes.SERVICE_STATUS) { launchSingleTop = true } },
                        onSettings = { navController.navigate(Routes.SETTINGS) },
                        onOrder = { navController.navigate(Routes.checkoutForOrder(it)) },
                        onConnect = {
                            navController.navigate(Routes.HOME) { popUpTo(0) { inclusive = true } }
                        }
                    )
                }

                composable(Routes.RENEWAL) {
                    CompositionLocalProvider(LocalPlanVisibility provides this) {
                        PlansScreen(
                            onBack = { navController.popBackStack() },
                            onSelectPlan = { planId ->
                                navController.navigate(Routes.checkoutForPlan(planId))
                            },
                            onResumeOrder = { orderId ->
                                navController.navigate(Routes.checkoutForOrder(orderId))
                            },
                            onOpenOrders = {
                                navController.navigate(Routes.ORDERS) { launchSingleTop = true }
                            }
                        )
                    }
                }

                composable(
                    route = Routes.CHECKOUT_PLAN,
                    arguments = listOf(navArgument("planId") { type = NavType.StringType })
                ) { entry ->
                    val planId = entry.arguments?.getString("planId")
                    CompositionLocalProvider(LocalPlanVisibility provides this) {
                        CheckoutScreen(
                            onSupport = { orderId ->
                                navController.navigate(if (orderId == null) Routes.SUPPORT else "support_order/$orderId") { launchSingleTop = true }
                            },
                            planId = planId,
                            orderId = null,
                            onBack = { navController.popBackStack() },
                            onOpenOrders = {
                                navController.navigate(Routes.ORDERS) { launchSingleTop = true }
                            },
                            onViewSubscription = {
                                navController.navigate(Routes.SUBSCRIPTION) {
                                    popUpTo(Routes.HOME)
                                    launchSingleTop = true
                                }
                            },
                            onDoneHome = {
                                navController.navigate(Routes.HOME) {
                                    popUpTo(navController.graph.id)
                                }
                            }
                        )
                    }
                }

                composable(
                    route = Routes.CHECKOUT_ORDER,
                    arguments = listOf(
                        navArgument("orderId") { type = NavType.StringType },
                        navArgument("gatewayReturn") {
                            type = NavType.BoolType
                            defaultValue = false
                        }
                    )
                ) { entry ->
                    val orderId = entry.arguments?.getString("orderId")
                    CheckoutScreen(
                        onSupport = { orderId ->
                            navController.navigate(if (orderId == null) Routes.SUPPORT else "support_order/$orderId") { launchSingleTop = true }
                        },
                        planId = null,
                        orderId = orderId,
                        verifyReturnedPayment = entry.arguments?.getBoolean("gatewayReturn") == true,
                        onBack = { navController.popBackStack() },
                        onOpenOrders = {
                            navController.navigate(Routes.ORDERS) { launchSingleTop = true }
                        },
                        onViewSubscription = {
                            navController.navigate(Routes.SUBSCRIPTION) {
                                popUpTo(Routes.HOME)
                                launchSingleTop = true
                            }
                        },
                        onDoneHome = {
                            navController.navigate(Routes.HOME) {
                                popUpTo(navController.graph.id)
                            }
                        }
                    )
                }

                composable(Routes.ORDERS) {
                    OrdersScreen(
                        onOpenAccount = { navController.navigate(Routes.ACCOUNT) { launchSingleTop = true } },
                        onBack = { navController.popBackStack() },
                        onOpenPlans = {
                            navController.navigate(Routes.RENEWAL) { launchSingleTop = true }
                        },
                        onResumeOrder = { orderId ->
                            navController.navigate(Routes.checkoutForOrder(orderId))
                        }
                    )
                }

                composable(Routes.SETTINGS) {
                    SettingsScreen(
                        onOpenSplitTunneling = { navController.navigate(Routes.SPLIT_TUNNEL) { launchSingleTop = true } },
                        onOpenRoutingRules = { navController.navigate(Routes.ROUTING_RULES) { launchSingleTop = true } },
                        onOpenDiagnostics = { navController.navigate(Routes.DIAGNOSTICS) { launchSingleTop = true } },
                        onOpenProfiles = { navController.navigate(Routes.PROFILES) { launchSingleTop = true } },
                        onOpenStatistics = { navController.navigate(Routes.STATISTICS) { launchSingleTop = true } },
                        onOpenLogs = { navController.navigate(Routes.LOGS) { launchSingleTop = true } },
                        onLoggedOut = {
                            navController.navigate(Routes.LOGIN) {
                                popUpTo(0) { inclusive = true }
                            }
                        }
                    )
                }

                composable(Routes.SPLIT_TUNNEL) {
                    SplitTunnelScreen(onBack = { navController.popBackStack() })
                }

                composable(Routes.DIAGNOSTICS) {
                    DiagnosticsScreen(onBack = { navController.popBackStack() },
                        onSupport = { report -> navController.navigate("support_context/${report.network}/${report.failure}") },
                        onServers = { navController.navigate(Routes.SERVERS) },
                        onSubscription = { navController.navigate(Routes.SUBSCRIPTION) })
                }

                composable(Routes.ROUTING_RULES) {
                    RoutingRulesScreen(onBack = { navController.popBackStack() })
                }

                composable(Routes.PROFILES) {
                    ProfilesScreen(onBack = { navController.popBackStack() })
                }

                composable(Routes.STATISTICS) {
                    StatisticsScreen(onBack = { navController.popBackStack() })
                }

                composable(Routes.LOGS) {
                    LogsScreen(onBack = { navController.popBackStack() })
                }
            }

            if (currentRoute in mainRoutes) {
                FloatingPillBottomDock(
                    destinations = dockDestinations,
                    currentRoute = currentRoute,
                    onSelect = { target ->
                        if (target != currentRoute) {
                            navController.navigate(target) {
                                popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                                launchSingleTop = true
                                restoreState = true
                            }
                        }
                    },
                    modifier = dockModifier
                )
            }
        }
    }
}
