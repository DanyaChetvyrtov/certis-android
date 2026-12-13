package ru.digitalhustle.certis.ui

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import ru.digitalhustle.certis.account.AccountScreen
import ru.digitalhustle.certis.account.AccountStatus
import ru.digitalhustle.certis.account.AccountViewModel
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import ru.digitalhustle.certis.R
import ru.digitalhustle.certis.analytics.AnalyticsApi
import ru.digitalhustle.certis.analytics.AnalyticsScreen
import ru.digitalhustle.certis.analytics.AnalyticsViewModel
import ru.digitalhustle.certis.budget.BudgetApi
import ru.digitalhustle.certis.budget.BudgetScreen
import ru.digitalhustle.certis.budget.BudgetViewModel
import ru.digitalhustle.certis.category.CategoriesScreen
import ru.digitalhustle.certis.category.CategoriesViewModel
import ru.digitalhustle.certis.category.CategoryApi
import ru.digitalhustle.certis.goal.GoalApi
import ru.digitalhustle.certis.goal.GoalsScreen
import ru.digitalhustle.certis.goal.GoalsViewModel
import ru.digitalhustle.certis.transaction.TransactionApi
import ru.digitalhustle.certis.transaction.TransactionsScreen
import ru.digitalhustle.certis.transaction.TransactionsViewModel

private enum class MainDestination(
    val route: String,
    @param:StringRes val title: Int,
    @param:DrawableRes val icon: Int,
) {
    Analytics("analytics", R.string.analytics, R.drawable.nav_analytics),
    Transactions("transactions", R.string.transactions, R.drawable.nav_transfers),
    Budget("budget", R.string.budget, R.drawable.nav_budget),
    Goals("goals", R.string.goals, R.drawable.nav_goals),
    Profile("profile", R.string.profile, R.drawable.nav_profile),
}

private const val CategoriesRoute = "categories"
private const val PlannedTransactionsRoute = "planned_transactions"

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun CertisApp(
    account: AccountViewModel,
    onLanguageChange: (AppLanguage) -> Unit,
    onThemeChange: (Boolean) -> Unit,
) {
    val accountState by account.state.collectAsStateWithLifecycle()
    if (accountState.status != AccountStatus.SignedIn) {
        Scaffold { padding ->
            AccountScreen(accountState, account, Modifier.padding(padding))
        }
        return
    }
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route ?: MainDestination.Analytics.route
    val currentTab = MainDestination.entries.firstOrNull { it.route == currentRoute }

    Scaffold(
        topBar = {
            if (currentTab == null) {
                TopAppBar(
                    title = {},
                    navigationIcon = {
                        IconButton(onClick = { navController.navigateUp() }) {
                            Icon(Icons.AutoMirrored.Outlined.ArrowBack, stringResource(R.string.navigate_back))
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
                )
            }
        },
        bottomBar = {
            if (currentTab != null) {
                Column {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    NavigationBar(containerColor = MaterialTheme.colorScheme.surface, tonalElevation = 0.dp) {
                        MainDestination.entries.forEach { destination ->
                            NavigationBarItem(
                                selected = currentTab == destination,
                                onClick = {
                                    navController.navigate(destination.route) {
                                        popUpTo(navController.graph.findStartDestination().id) {
                                            saveState = true
                                        }
                                        launchSingleTop = true
                                        restoreState = true
                                    }
                                },
                                icon = { Icon(painterResource(destination.icon), contentDescription = null) },
                                label = {
                                    Text(
                                        text = stringResource(destination.title),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                },
                                colors = NavigationBarItemDefaults.colors(
                                    indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                                    selectedIconColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                ),
                            )
                        }
                    }
                }
            }
        },
    ) { padding ->
        NavHost(
            navController = navController,
            startDestination = MainDestination.Analytics.route,
            modifier = Modifier.padding(padding),
        ) {
            composable(MainDestination.Analytics.route) {
                val model: AnalyticsViewModel = viewModel(factory = viewModelFactory {
                    initializer {
                        AnalyticsViewModel(
                            api = AnalyticsApi(account.client),
                            currency = accountState.profile?.details?.currency ?: "RUB",
                            onSessionExpired = account::onSessionExpired,
                        )
                    }
                })
                AnalyticsScreen(model) {
                    navController.navigate(CategoriesRoute) { launchSingleTop = true }
                }
            }
            composable(MainDestination.Transactions.route) {
                val model: TransactionsViewModel = viewModel(factory = viewModelFactory {
                    initializer {
                        TransactionsViewModel(
                            api = TransactionApi(account.client),
                            categoryApi = CategoryApi(account.client),
                            onSessionExpired = account::onSessionExpired,
                        )
                    }
                })
                TransactionsScreen(
                    model,
                    preferredCurrency = accountState.profile?.details?.currency ?: "RUB",
                    onCategories = { navController.navigate(CategoriesRoute) { launchSingleTop = true } },
                    onPlanned = { navController.navigate(PlannedTransactionsRoute) { launchSingleTop = true } },
                )
            }
            composable(MainDestination.Budget.route) {
                val model: BudgetViewModel = viewModel(factory = viewModelFactory {
                    initializer {
                        BudgetViewModel(
                            api = BudgetApi(account.client),
                            categoryApi = CategoryApi(account.client),
                            currency = accountState.profile?.details?.currency ?: "RUB",
                            onSessionExpired = account::onSessionExpired,
                        )
                    }
                })
                BudgetScreen(model)
            }
            composable(MainDestination.Goals.route) {
                val model: GoalsViewModel = viewModel(factory = viewModelFactory {
                    initializer {
                        GoalsViewModel(
                            api = GoalApi(account.client),
                            transactions = TransactionApi(account.client),
                            currency = accountState.profile?.details?.currency ?: "RUB",
                            onSessionExpired = account::onSessionExpired,
                        )
                    }
                })
                GoalsScreen(model)
            }
            composable(MainDestination.Profile.route) {
                AccountScreen(accountState, account) {
                    AppearanceSettings(onLanguageChange, onThemeChange)
                }
            }
            composable(CategoriesRoute) {
                val model: CategoriesViewModel = viewModel(factory = viewModelFactory {
                    initializer {
                        CategoriesViewModel(
                            api = CategoryApi(account.client),
                            transactions = TransactionApi(account.client),
                            currency = accountState.profile?.details?.currency ?: "RUB",
                            onSessionExpired = account::onSessionExpired,
                        )
                    }
                })
                CategoriesScreen(model)
            }
            composable(PlannedTransactionsRoute) {
                SectionScreen(R.string.planned_transactions)
            }
        }
    }
}
