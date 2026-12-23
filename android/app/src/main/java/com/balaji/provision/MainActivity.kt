package com.balaji.provision

import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.Lifecycle
import androidx.compose.ui.platform.LocalLifecycleOwner
import android.app.Activity
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsTopHeight
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import com.balaji.provision.ui.components.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import com.balaji.provision.ui.components.TextButton
import com.balaji.provision.ui.i18n.LocalizedText as Text
import com.balaji.provision.ui.i18n.tr
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavController
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.balaji.provision.ui.components.NavPill
import com.balaji.provision.ui.components.NAV_PILL_BOTTOM_MARGIN_DP
import com.balaji.provision.ui.components.rememberReduceMotion
import com.balaji.provision.ui.account.AccountViewModel
import com.balaji.provision.ui.auth.AuthViewModel
import com.balaji.provision.ui.auth.LoginScreen
import com.balaji.provision.ui.cart.CartScreen
import com.balaji.provision.ui.cart.CartViewModel
import com.balaji.provision.ui.catalog.CatalogScreen
import com.balaji.provision.ui.catalog.ProductDetailsLoading
import com.balaji.provision.ui.catalog.ProductDetailsScreen
import com.balaji.provision.ui.catalog.ProductViewModel
import com.balaji.provision.ui.categories.CategoriesScreen
import com.balaji.provision.ui.home.HomeScreen
import com.balaji.provision.ui.i18n.AppLanguage
import com.balaji.provision.ui.i18n.AppStrings
import com.balaji.provision.ui.i18n.LanguageViewModel
import com.balaji.provision.ui.i18n.LocalAppStrings
import com.balaji.provision.ui.navigation.shouldConfirmExitBeforeClosing
import com.balaji.provision.ui.onboarding.CustomerDetailsScreen
import com.balaji.provision.ui.orders.ModifyOrderScreen
import com.balaji.provision.ui.orders.OrderTrackingScreen
import com.balaji.provision.ui.orders.OrdersScreen
import com.balaji.provision.ui.swipe.SwipeShopScreen
import com.balaji.provision.ui.profile.LegalPage
import com.balaji.provision.ui.profile.LegalScreen
import com.balaji.provision.ui.profile.ProfileScreen
import com.balaji.provision.ui.requests.ProductRequestsScreen
import com.balaji.provision.ui.splash.SplashScreen
import com.balaji.provision.ui.manager.AppLook
import com.balaji.provision.ui.staff.StaffApp
import com.balaji.provision.ui.theme.BalajiDesign
import com.balaji.provision.ui.theme.BalajiTheme
import com.balaji.provision.ui.theme.ThemeTransitionHost
import com.balaji.provision.ui.theme.ThemeViewModel
import com.balaji.provision.ui.theme.effectiveDarkTheme
import com.balaji.provision.ui.theme.rememberThemeTransitionController
import com.balaji.provision.ui.update.UpdateSurface
import com.balaji.provision.ui.coachmarks.CoachMarksOverlay
import com.balaji.provision.ui.coachmarks.CoachMarkRegistry
import com.balaji.provision.ui.coachmarks.CoachMarksViewModel
import com.balaji.provision.ui.coachmarks.LocalCoachMarkRegistry
import com.balaji.provision.ui.coachmarks.coachMarkPageFor
import com.balaji.provision.ui.invite.WelcomeViewModel
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.delay

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        com.balaji.provision.push.PushChannels.ensure(this)
        if (android.os.Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) !=
            android.content.pm.PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(arrayOf(android.Manifest.permission.POST_NOTIFICATIONS), 1001)
        }
        enableEdgeToEdge()
        setContent {
            val themeViewModel: ThemeViewModel = hiltViewModel()
            val storedDarkTheme by themeViewModel.storedDarkTheme.collectAsState()
            // Follow the system until the customer chooses on Profile; from then on the
            // stored value wins (and only the switch changes it).
            val darkTheme = effectiveDarkTheme(storedDarkTheme, isSystemInDarkTheme())
            val languageViewModel: LanguageViewModel = hiltViewModel()
            val language by languageViewModel.language.collectAsState()
            val strings = remember(language) { AppStrings(language) }
            CompositionLocalProvider(LocalAppStrings provides strings) {
                BalajiTheme(darkTheme = darkTheme) {
                    MainAppScreen(
                        isDarkTheme = darkTheme,
                        onToggleTheme = themeViewModel::setDarkTheme,
                        language = language,
                        onLanguageChange = languageViewModel::setLanguage
                    )
                }
            }
        }
    }
}

@Composable
fun MainAppScreen(
    isDarkTheme: Boolean = false,
    onToggleTheme: (Boolean) -> Unit = {},
    language: AppLanguage = AppLanguage.ENGLISH,
    onLanguageChange: (AppLanguage) -> Unit = {}
) {
    // The opening animation lies over the live app, so startup work continues underneath. It ends
    // itself after its three seconds, or on a tap; the limit here only covers a phone that cannot
    // play it. With reduced motion the still logo shows briefly instead. The staff app has none.
    var splashVisible by rememberSaveable { mutableStateOf(!BuildConfig.IS_STAFF) }
    val reduceMotion = rememberReduceMotion()

    LaunchedEffect(reduceMotion) {
        delay(if (reduceMotion) 600L else 5_000L)
        splashVisible = false
    }

    // The Home header paints its brand orange behind the status bar, the way the reference board
    // does. The status-bar strip above the inset content therefore has to be painted with the
    // header rather than left showing the page background, and the bar's icons have to flip to
    // white while it is showing. Only Home asks for this; every other route keeps the old look.
    var brandStatusBar by remember { mutableStateOf(false) }

    ApplySystemBarAppearance(brandStatusBar)

    // Play handles updates for Play-distributed builds; direct builds provide their own prompt.
    UpdateSurface()
    // Keeps this install registered for push once the session is available (both flavours).
    hiltViewModel<com.balaji.provision.push.PushSyncViewModel>()

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        // The status-bar strip that continues the Home header upwards. It is the header's own top
        // stop (see [BalajiDesign.HeaderTop]), so the seam between the strip and the header is one
        // colour and does not read as a line. Drawn before the content box, which starts below the
        // bar, so it is only ever visible in the bar itself.
        if (brandStatusBar) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .fillMaxWidth()
                    .windowInsetsTopHeight(WindowInsets.statusBars)
                    .background(BalajiDesign.HeaderTop)
            )
        }

        // The app content stays inside the system bars, while the splash paints
        // over the whole window (including the bar areas) so launch is edge to
        // edge instead of letterboxed. The shell's Scaffold explicitly opts out
        // of its own system-bar padding: this is the only inset owner, which
        // prevents the doubled top/bottom gaps that made the app look shrunk.
        Box(
            modifier = Modifier
                .fillMaxSize()
                .safeDrawingPadding()
        ) {
            if (BuildConfig.IS_STAFF) {
                // Every staff page has the orange top, the pages before sign-in included.
                LaunchedEffect(Unit) { brandStatusBar = true }
                StaffApp(AppLook(isDarkTheme, onToggleTheme, language, onLanguageChange))
            } else {
                CustomerApp(
                    isDarkTheme = isDarkTheme,
                    onToggleTheme = onToggleTheme,
                    language = language,
                    onLanguageChange = onLanguageChange,
                    onBrandStatusBarChange = { brandStatusBar = it }
                )
            }
        }

        AnimatedVisibility(
            visible = splashVisible,
            exit = fadeOut(
                animationSpec = tween(
                    durationMillis = if (reduceMotion) 0 else 320
                )
            )
        ) {
            SplashScreen(onFinished = { splashVisible = false })
        }
    }
}

/**
 * Keep the status/navigation bar icons legible when the in-app theme does not
 * match the system theme. [enableEdgeToEdge] only reads the system setting at
 * launch; the customer app can switch theme independently.
 *
 * [brandStatusBar] is true while the Home header is painting the status-bar strip orange. Orange
 * is a mid-tone, so the bar's clock and battery icons have to go white there even in light theme,
 * which is what the reference board shows.
 */
@Composable
private fun ApplySystemBarAppearance(brandStatusBar: Boolean) {
    val view = LocalView.current
    val darkIcons = !brandStatusBar &&
        MaterialTheme.colorScheme.background.luminance() > 0.5f
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window ?: return@SideEffect
            WindowCompat.getInsetsController(window, view).apply {
                isAppearanceLightStatusBars = darkIcons
                isAppearanceLightNavigationBars = darkIcons
            }
        }
    }
}

@Composable
private fun CustomerApp(
    isDarkTheme: Boolean,
    onToggleTheme: (Boolean) -> Unit,
    language: AppLanguage = AppLanguage.ENGLISH,
    onLanguageChange: (AppLanguage) -> Unit = {},
    onBrandStatusBarChange: (Boolean) -> Unit = {}
) {
    val authViewModel: AuthViewModel = hiltViewModel()
    val accountViewModel: AccountViewModel = hiltViewModel()
    val coachMarksViewModel: CoachMarksViewModel = hiltViewModel()
    val authState by authViewModel.state.collectAsState()
    val accountState by accountViewModel.state.collectAsState()
    val profile = accountState.profile

    // The on-page coach marks belong to a sign-in, not to a restored cold-start
    // session. AuthViewModel records one event per successful OTP/password login
    // and this consumes it, so rotation or a later app launch cannot replay the
    // tour. Each page shows its own arrow-and-message tip on first visit.
    LaunchedEffect(authState.loginEvent) {
        if (authState.loginEvent != null) {
            coachMarksViewModel.armForLogin()
            authViewModel.consumeLoginEvent()
        }
    }

    // Every branch below the shell draws on the page background, so the orange status-bar strip
    // has to be taken back down whenever the shell is not what is on screen - sign-out, the
    // first-run details form, an error screen - or the bar would stay orange over them.
    val inShell = authState.session != null &&
        accountState.hasLoaded &&
        profile != null &&
        profile.role == "customer" &&
        !profile.displayName.isNullOrBlank()
    // The sign-in pages carry the same orange top as Home.
    val onSignInPage = authState.session == null ||
        (accountState.hasLoaded && profile?.role == "customer" && profile.displayName.isNullOrBlank())
    LaunchedEffect(inShell, onSignInPage) {
        if (!inShell) onBrandStatusBarChange(onSignInPage)
    }

    // A friend's code that came with the install, or was typed at sign-in, is used once the
    // account is there.
    val welcomeViewModel: WelcomeViewModel = hiltViewModel()
    val customerId = profile?.takeIf { it.role == "customer" }?.let { authState.session?.userId }
    LaunchedEffect(customerId) { if (customerId != null) welcomeViewModel.useInvite() }
    val inviteMessage by welcomeViewModel.message.collectAsState()
    inviteMessage?.let { message ->
        val text = tr(message)
        val context = LocalContext.current
        LaunchedEffect(message) {
            Toast.makeText(context, text, Toast.LENGTH_LONG).show()
            welcomeViewModel.messageShown()
        }
    }

    when {
        authState.session == null -> {
            LaunchedEffect(Unit) { welcomeViewModel.loadStorePhone() }
            LoginScreen(
                viewModel = authViewModel,
                invite = welcomeViewModel.invite.collectAsState().value,
                storePhone = welcomeViewModel.storePhone.collectAsState().value,
                language = language,
                onLanguageChange = onLanguageChange,
                onInviteCode = welcomeViewModel::setInviteCode
            )
        }

        !accountState.hasLoaded -> CustomerLoadingScreen()

        profile == null -> CustomerAccountErrorScreen(
            message = accountState.error ?: "Could not load your account.",
            onRetry = { accountViewModel.refresh(force = true) },
            onSignOut = authViewModel::signOut
        )

        profile.role != "customer" -> CustomerAccountErrorScreen(
            message = "This account belongs to store staff. Use the Balaji Staff app instead.",
            onRetry = { accountViewModel.refresh(force = true) },
            onSignOut = authViewModel::signOut
        )

        profile.displayName.isNullOrBlank() -> CustomerDetailsScreen(
            phone = profile.phone ?: authState.session?.phone,
            isSaving = accountState.isSaving,
            accountError = accountState.error,
            language = language,
            onLanguageChange = onLanguageChange,
            onSaveName = { name, onResult ->
                accountViewModel.updateDisplayName(name) { success, message -> onResult(success, message) }
            },
            onSignOut = authViewModel::signOut
        )

        else -> Box(modifier = Modifier.fillMaxSize()) {
            ThemeTransitionHost {
                CustomerShell(
                    accountViewModel = accountViewModel,
                    coachMarksViewModel = coachMarksViewModel,
                    isDarkTheme = isDarkTheme,
                    onToggleTheme = onToggleTheme,
                    language = language,
                    onLanguageChange = onLanguageChange,
                    onBrandStatusBarChange = onBrandStatusBarChange
                )
            }
        }
    }
}

@Composable
private fun CustomerLoadingScreen() {
    // A Surface is required for the text colour to follow the theme: without one the
    // default LocalContentColor stayed black, so this gate rendered black-on-dark after
    // a dark-theme launch (device screenshot 2026-12-18).
    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background
    ) {
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                CircularProgressIndicator(
                    modifier = Modifier.size(36.dp),
                    color = MaterialTheme.colorScheme.primary
                )
                Text(
                    "Loading your account…",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun CustomerAccountErrorScreen(
    message: String,
    onRetry: () -> Unit,
    onSignOut: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                "Could not load your account",
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onBackground,
                textAlign = TextAlign.Center
            )
            Text(
                message,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
            Button(onClick = onRetry, modifier = Modifier.fillMaxWidth(0.6f)) {
                Text("Try again")
            }
            OutlinedButton(onClick = onSignOut) {
                Text("Sign out")
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CustomerShell(
    accountViewModel: AccountViewModel,
    coachMarksViewModel: CoachMarksViewModel,
    isDarkTheme: Boolean,
    onToggleTheme: (Boolean) -> Unit,
    language: AppLanguage = AppLanguage.ENGLISH,
    onLanguageChange: (AppLanguage) -> Unit = {},
    onBrandStatusBarChange: (Boolean) -> Unit = {}
) {
    val navController = rememberNavController()
    val cartViewModel: CartViewModel = hiltViewModel()
    val productViewModel: ProductViewModel = hiltViewModel()
    val favouritesViewModel: com.balaji.provision.ui.favourites.FavouritesViewModel = hiltViewModel()
    val lifecycleOwner = LocalLifecycleOwner.current
    LaunchedEffect(lifecycleOwner) {
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.RESUMED) { productViewModel.reloadIfNeeded() }
    }
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = navBackStackEntry?.destination?.route.orEmpty()

    // Back on the start destination has nothing to pop, so the system would finish the
    // activity on the first press. Testers reported accidental exits from Home, so Home
    // asks once and every other route keeps popping normally (see shouldConfirmExitBeforeClosing).
    val context = LocalContext.current
    var showExitConfirm by remember { mutableStateOf(false) }
    BackHandler(enabled = shouldConfirmExitBeforeClosing(currentRoute)) {
        showExitConfirm = true
    }
    if (showExitConfirm) {
        AlertDialog(
            onDismissRequest = { showExitConfirm = false },
            title = { Text("Exit the app?") },
            text = { Text("Do you want to exit the app?") },
            confirmButton = {
                TextButton(
                    onClick = {
                        showExitConfirm = false
                        (context as? Activity)?.finish()
                    }
                ) {
                    Text("Exit", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { showExitConfirm = false }) {
                    Text("Stay")
                }
            }
        )
    }

    // Home is the only route whose header runs behind the status bar, so it is the only one that
    // asks the shell for the orange strip and the white bar icons. Re-run on every destination
    // change, including the moment the graph first resolves.
    LaunchedEffect(currentRoute) {
        onBrandStatusBarChange(currentRoute == "home")
    }
    // The pill is drawn over the page rather than reserving a strip, so it only appears on the
    // screens that were built to clear it: the four tab destinations and the product listing
    // they lead to.
    // Full-screen flows (product details, account, order tracking, requests, favourites, legal)
    // show no pill, which also means nothing there can end up hidden behind one. The old strip
    // reserved space on every route; an overlay cannot, so the set is deliberately narrower.
    // The basket is in this list and now also carries the checkout, so its place-order bar
    // reserves the pill itself rather than relying on the shell.
    // "swipe-shop" stays in this set even though the tab is temporarily hidden (2026-12-19):
    // its route is kept intact so re-enabling the feature does not need a shell change again.
    val showBottomBar = currentRoute == "home" || currentRoute == "categories" ||
        currentRoute == "orders" || currentRoute == "cart" ||
        currentRoute == "swipe-shop" ||
        currentRoute.startsWith("listing/")

    Scaffold(
        // MainAppScreen already applies safeDrawingPadding around the whole
        // app. Opting out here stops the Scaffold from adding the status/nav
        // bar insets a second time (the cause of the extra gap at the top and
        // bottom of every shell screen).
        contentWindowInsets = WindowInsets(0, 0, 0, 0)
    ) { innerPadding ->
        // One registry for the whole shell: screens register their features
        // (via Modifier.coachMarkTarget) and the coach-mark overlay reads the
        // bounds to draw its arrow at the real element.
        val registry = remember { CoachMarkRegistry() }
        CompositionLocalProvider(LocalCoachMarkRegistry provides registry) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                AppNavHost(
                    navController = navController,
                    cartViewModel = cartViewModel,
                    productViewModel = productViewModel,
                    favouritesViewModel = favouritesViewModel,
                    accountViewModel = accountViewModel,
                    coachMarksViewModel = coachMarksViewModel,
                    isDarkTheme = isDarkTheme,
                    onToggleTheme = onToggleTheme,
                    language = language,
                    onLanguageChange = onLanguageChange
                )

                // On-page coach marks (arrow + message pointing at real UI) overlay.
                // Drawn over the nav host but under the floating pill so tips can point
                // at content and the pill stays tappable.
                CoachMarksOverlay(
                    pageKey = coachMarkPageFor(currentRoute),
                    registry = registry,
                    viewModel = coachMarksViewModel
                )

                // The customer pill floats over the content instead of reserving a strip, so it is
                // drawn here rather than in Scaffold's bottomBar. Every screen under this scaffold
                // pays for it with com.balaji.provision.ui.components.navPillReserve() bottom
                // padding, or its last row would scroll into a region the pill covers.
                //
                // This shell is customer-only (MainAppScreen routes staff to StaffApp, which owns
                // its own navigation), so there is no staff variant of the bar to keep in sync.
                //
                // Hidden while the keyboard is up. The window shrinks to the space above the IME,
                // which parks the pill across the middle of whatever the customer is typing into -
                // measured on the empty catalogue, where it covered the "Clear search" button. Back
                // dismisses the keyboard first, so the pill comes straight back.
                if (showBottomBar) {
                    CustomerNavPill(
                        navController = navController,
                        cartViewModel = cartViewModel,
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .navigationBarsPadding()
                            .padding(bottom = NAV_PILL_BOTTOM_MARGIN_DP.dp)
                    )
                }
            }
        }
    }
}

/**
 * The pill with what it needs from the basket and the keyboard. The shell must not read either: it
 * holds the navigation graph, and every change of theirs would build the whole graph again.
 */
@Composable
private fun CustomerNavPill(
    navController: NavHostController,
    cartViewModel: CartViewModel,
    modifier: Modifier = Modifier
) {
    val cart by cartViewModel.cart.collectAsState()
    val ime = WindowInsets.ime
    val density = LocalDensity.current
    val imeVisible by remember(ime, density) { derivedStateOf { ime.getBottom(density) > 0 } }
    if (!imeVisible) {
        NavPill(
            navController = navController,
            cartCount = cart.items.size,
            onSelect = { route -> navigateToTab(navController, route) },
            modifier = modifier
        )
    }
}

fun navigateToTab(navController: NavHostController, route: String) {
    // A tab is a starting point, not a stack. This used to pop with `saveState = true` and
    // navigate with `restoreState = true`, which saved every screen opened *from* a tab as part
    // of that tab and put them back on top of it. The visible result was that leaving the empty
    // basket through "Start shopping" and then tapping Basket kept the catalogue on screen, and
    // only Back revealed the basket that had been restored underneath. The tab's own data lives
    // in its ViewModel, so dropping the saved composition loses nothing but scroll position.
    val startId = navController.graph.findStartDestination().id
    navController.popBackStack(startId, inclusive = false)
    navController.navigate(route) {
        launchSingleTop = true
        restoreState = false
    }
}

@Composable
fun AppNavHost(
    navController: NavHostController,
    cartViewModel: CartViewModel,
    productViewModel: ProductViewModel,
    favouritesViewModel: com.balaji.provision.ui.favourites.FavouritesViewModel,
    accountViewModel: AccountViewModel,
    coachMarksViewModel: CoachMarksViewModel,
    isDarkTheme: Boolean,
    onToggleTheme: (Boolean) -> Unit,
    language: AppLanguage = AppLanguage.ENGLISH,
    onLanguageChange: (AppLanguage) -> Unit = {}
) {
    // Going back to Home after a theme toggle plays the ink reveal there. The default cross-fade
    // would show Profile and Home on top of each other inside the opening circle, so that one
    // return swaps screens instantly. Every other navigation keeps the default fade.
    val themeTransition = rememberThemeTransitionController()
    // Started from the navigation event, not from Home's own composition: the listener runs before
    // Home is drawn, so the cover is already up in the first frame that contains it. Starting it
    // from a LaunchedEffect in Home showed both screens uncovered for about 200 ms.
    DisposableEffect(navController, themeTransition) {
        val listener = NavController.OnDestinationChangedListener { _, destination, _ ->
            if (destination.route == "home") themeTransition?.onHomeVisible()
        }
        navController.addOnDestinationChangedListener(listener)
        onDispose { navController.removeOnDestinationChangedListener(listener) }
    }
    NavHost(navController = navController, startDestination = "home") {
        composable(
            route = "home",
            popEnterTransition = {
                if (themeTransition?.ownsReturnToHome == true) EnterTransition.None
                else fadeIn(tween(700))
            }
        ) {
            HomeScreen(
                productViewModel = productViewModel,
                accountViewModel = accountViewModel,
                cartViewModel = cartViewModel,
                onNavigateToCatalog = {
                    navController.navigate(listingRoute("all", focusSearch = false))
                },
                onNavigateToSearch = {
                    navController.navigate(listingRoute("all", focusSearch = true))
                },
                onNavigateToCategory = { categoryId ->
                    navController.navigate(listingRoute(categoryId, focusSearch = false))
                },
                onNavigateToProduct = { productId ->
                    navController.navigate("product/$productId")
                },
                onNavigateToCart = { navigateToTab(navController, "cart") },
                onNavigateToOrders = { navigateToTab(navController, "orders") },
                onNavigateToAccount = { navController.navigate("account") },
                onNavigateToCategories = { navigateToTab(navController, "categories") },
                onNavigateToShoppingList = { navController.navigate("shopping-list") },
                onRequestItem = { navController.navigate("requests") }
            )
        }
        // Temporarily hidden from the customer UI (debug phase, owner instruction 2026-12-19):
        // no tab and no card links here any more. The route, screen, ViewModel and swipe logic
        // are deliberately kept intact so the feature can be re-enabled by restoring the
        // NavItem in NavPill.customerNavItems() - nothing else was removed.
        composable("swipe-shop") {
            SwipeShopScreen(
                onBack = { navController.popBackStack() },
                onOpenProduct = { productId -> navController.navigate("product/$productId") },
                onOpenBasket = { navigateToTab(navController, "cart") }
            )
        }
        composable("categories") {
            CategoriesScreen(
                productViewModel = productViewModel,
                onNavigateToSearch = { query ->
                    navController.navigate(listingRoute("all", focusSearch = true, query = query))
                },
                onOpenCategory = { categoryId ->
                    navController.navigate(listingRoute(categoryId, focusSearch = false))
                },
                // A composed rail on the Categories page shows real products, so tapping one has
                // to reach its details exactly as it does from Home.
                onOpenProduct = { productId ->
                    navController.navigate("product/$productId")
                }
            )
        }
        composable(
            route = "listing/{categoryId}?focusSearch={focusSearch}&query={query}",
            arguments = listOf(
                navArgument("categoryId") { type = NavType.StringType },
                navArgument("focusSearch") {
                    type = NavType.BoolType
                    defaultValue = false
                },
                navArgument("query") {
                    type = NavType.StringType
                    defaultValue = ""
                }
            )
        ) { backStackEntry ->
            val categoryId = backStackEntry.arguments?.getString("categoryId").orEmpty()
            val focusSearch = backStackEntry.arguments?.getBoolean("focusSearch") ?: false
            val searchQuery = backStackEntry.arguments?.getString("query").orEmpty()

            CatalogScreen(
                viewModel = productViewModel,
                cartViewModel = cartViewModel,
                categoryId = categoryId,
                focusSearch = focusSearch,
                initialQuery = searchQuery,
                onBack = { navController.popBackStack() },
                onNavigateToCart = { navigateToTab(navController, "cart") },
                onNavigateToProduct = { productId ->
                    navController.navigate("product/$productId")
                },
                onRequestItem = { navController.navigate("requests") }
            )
        }
        composable(
            route = "product/{productId}",
            arguments = listOf(navArgument("productId") { type = NavType.StringType })
        ) { backStackEntry ->
            val productId = backStackEntry.arguments?.getString("productId").orEmpty()
            val products by productViewModel.products.collectAsState()
            val allGroups by productViewModel.variantGroups.collectAsState()
            val isLoading by productViewModel.isLoading.collectAsState()
            val catalogueError by productViewModel.error.collectAsState()
            val cart by cartViewModel.cart.collectAsState()
            val favouriteState by favouritesViewModel.state.collectAsState()

            // Resolve the pack group from the live catalogue. The id passed in is
            // either a standalone product or any member of a variant group.
            val group = remember(productId, allGroups, products) {
                productViewModel.findVariantGroup(productId)
                    ?: allGroups.firstOrNull { it.variants.any { v -> v.id == productId } }
            }

            if (group != null) {
                ProductDetailsScreen(
                    group = group,
                    cart = cart,
                    onBack = { navController.popBackStack() },
                    onAddToCart = { id, qty -> cartViewModel.addItem(id, qty) },
                    onUpdateQuantity = { id, qty ->
                        if (qty <= 0) cartViewModel.removeItem(id)
                        else cartViewModel.updateQuantity(id, qty)
                    },
                    onRemoveFromCart = { id -> cartViewModel.removeItem(id) },
                    onOpenCart = { navController.navigate("cart") },
                    favouriteIds = favouriteState.ids,
                    onToggleFavourite = { favouritesViewModel.toggle(it) }
                )
            } else {
                ProductMissing(
                    loading = isLoading || (products.isEmpty() && catalogueError == null),
                    error = catalogueError,
                    onRetry = { productViewModel.loadData() },
                    onBack = { navController.popBackStack() }
                )
            }
        }
        composable("cart") {
            CartScreen(
                viewModel = cartViewModel,
                accountViewModel = accountViewModel,
                onOrderPlaced = {
                    cartViewModel.acknowledgeOrderPlacement()
                    navigateToTab(navController, "orders")
                },
                onNavigateToCatalog = {
                    navController.navigate(listingRoute("all", focusSearch = false))
                },
                onOpenProduct = { productId ->
                    navController.navigate("product/$productId")
                },
                onBack = {
                    if (!navController.popBackStack()) {
                        navigateToTab(navController, "home")
                    }
                }
            )
        }
        composable("orders") {
            OrdersScreen(
                onOpenOrder = { orderId ->
                    navController.navigate("order/$orderId")
                },
                onModifyOrder = { orderId ->
                    navController.navigate("order/$orderId/modify")
                }
            )
        }
        composable(
            route = "order/{orderId}",
            arguments = listOf(navArgument("orderId") { type = NavType.StringType })
        ) { backStackEntry ->
            val orderId = backStackEntry.arguments?.getString("orderId").orEmpty()
            OrderTrackingScreen(
                orderId = orderId,
                onModify = { navController.navigate("order/$orderId/modify") },
                onBack = { navController.popBackStack() }
            )
        }
        composable(
            route = "order/{orderId}/modify",
            arguments = listOf(navArgument("orderId") { type = NavType.StringType })
        ) { backStackEntry ->
            val orderId = backStackEntry.arguments?.getString("orderId").orEmpty()
            ModifyOrderScreen(
                orderId = orderId,
                onBack = { navController.popBackStack() },
                // Replaces this screen: Back from tracking must not return to a closed editor.
                onTrackOrder = {
                    navController.popBackStack()
                    navController.navigate("order/$orderId") { launchSingleTop = true }
                }
            )
        }
        composable(
            route = "account",
            popExitTransition = {
                if (themeTransition?.ownsReturnToHome == true) ExitTransition.None
                else fadeOut(tween(700))
            }
        ) {
            ProfileScreen(
                accountViewModel = accountViewModel,
                coachMarksViewModel = coachMarksViewModel,
                onBack = {
                    if (!navController.popBackStack()) {
                        navigateToTab(navController, "home")
                    }
                },
                isDarkTheme = isDarkTheme,
                onToggleTheme = onToggleTheme,
                language = language,
                onLanguageChange = onLanguageChange,
                onOpenPrivacy = { navController.navigate("legal/privacy") },
                onOpenTerms = { navController.navigate("legal/terms") },
                onOpenAccountDeletion = { navController.navigate("legal/account-deletion") },
                onOpenRequests = { navController.navigate("requests") },
                onOpenFavourites = {
                    favouritesViewModel.load()
                    navController.navigate("favourites")
                }
            )
        }
        composable("shopping-list") {
            com.balaji.provision.ui.shoppinglist.ShoppingListScreen(
                onBack = { navController.popBackStack() },
                onRequestItem = { item ->
                    navController.navigate("requests?item=${Uri.encode(item)}")
                },
                onOpenCart = { navController.navigate("cart") }
            )
        }
        composable(
            route = "requests?item={item}",
            arguments = listOf(
                navArgument("item") {
                    type = NavType.StringType
                    defaultValue = ""
                }
            )
        ) { backStackEntry ->
            ProductRequestsScreen(
                initialItem = backStackEntry.arguments?.getString("item").orEmpty(),
                onBack = { navController.popBackStack() }
            )
        }
        composable("favourites") {
            com.balaji.provision.ui.favourites.FavouritesScreen(
                onBack = { navController.popBackStack() },
                onOpenProduct = { productId -> navController.navigate("product/$productId") }
            )
        }
        composable(
            route = "legal/{page}",
            arguments = listOf(navArgument("page") { type = NavType.StringType })
        ) { backStackEntry ->
            val page = when (backStackEntry.arguments?.getString("page")) {
                "terms" -> LegalPage.TERMS
                "account-deletion" -> LegalPage.ACCOUNT_DELETION
                else -> LegalPage.PRIVACY
            }
            LegalScreen(page = page, onBack = { navController.popBackStack() })
        }
    }
}

@Composable
private fun ProductMissing(
    loading: Boolean,
    error: String?,
    onRetry: () -> Unit,
    onBack: () -> Unit
) {
    if (loading) {
        ProductDetailsLoading(onBack = onBack)
        return
    }
    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 4.dp, end = 6.dp, top = 8.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            androidx.compose.material3.IconButton(onClick = onBack) {
                Icon(Icons.Default.ArrowBack, contentDescription = tr("Back"))
            }
            Text("Product details", style = MaterialTheme.typography.titleMedium)
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(24.dp),
            contentAlignment = Alignment.Center
        ) {
            if (error != null) {
                com.balaji.provision.ui.components.ErrorState(
                    message = error,
                    onAction = onRetry
                )
            } else {
                com.balaji.provision.ui.components.EmptyState(
                    icon = androidx.compose.material.icons.Icons.Default.ShoppingCart,
                    title = "Product unavailable",
                    message = "This product may have been removed from the catalogue.",
                    actionLabel = "Back",
                    onAction = onBack
                )
            }
        }
    }
}

fun listingRoute(categoryId: String, focusSearch: Boolean, query: String = ""): String {
    val base = "listing/$categoryId?focusSearch=$focusSearch"
    return if (query.isBlank()) base else "$base&query=${Uri.encode(query)}"
}
