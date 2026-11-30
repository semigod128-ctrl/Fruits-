package com.example

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Inventory2
import androidx.compose.material.icons.outlined.ShoppingBasket
import androidx.compose.material.icons.outlined.Storefront
import androidx.compose.material.icons.rounded.Inventory2
import androidx.compose.material.icons.rounded.ShoppingBasket
import androidx.compose.material.icons.rounded.Storefront
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.data.remote.OrderNotificationService
import com.example.data.repository.MarketRepository
import com.example.ui.MarketUiEvent
import com.example.ui.MarketViewModel
import com.example.ui.auth.AuthScreen
import com.example.ui.auth.signOutUser
import com.example.ui.screens.CartCheckoutScreen
import com.example.ui.screens.ManageInventoryScreen
import com.example.ui.screens.MarketStoreScreen
import com.example.ui.theme.OrchardFreshTheme
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.launch

private enum class MarketTab(
    val labelRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val tag: String,
) {
    MARKET(R.string.nav_market, Icons.Rounded.Storefront, Icons.Outlined.Storefront, "nav_market_tab"),
    CART(R.string.nav_cart, Icons.Rounded.ShoppingBasket, Icons.Outlined.ShoppingBasket, "nav_cart_tab"),
    MANAGE(R.string.nav_manage, Icons.Rounded.Inventory2, Icons.Outlined.Inventory2, "nav_manage_tab"),
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            OrchardFreshTheme {
                OrchardFreshApp()
            }
        }
    }
}

@Composable
private fun OrchardFreshApp() {
    var currentUser by remember { mutableStateOf(Firebase.auth.currentUser) }

    DisposableEffect(Unit) {
        val listener = FirebaseAuth.AuthStateListener { auth ->
            currentUser = auth.currentUser
        }
        Firebase.auth.addAuthStateListener(listener)
        onDispose { Firebase.auth.removeAuthStateListener(listener) }
    }

    val user = currentUser
    if (user == null) {
        AuthScreen(
            onAuthSuccess = { currentUser = Firebase.auth.currentUser }
        )
    } else {
        key(user.uid) {
            AuthenticatedMarketShell(
                currentUserId = user.uid,
                userEmail = user.email,
                onSignedOut = { currentUser = null },
            )
        }
    }
}

@Composable
private fun AuthenticatedMarketShell(
    currentUserId: String,
    userEmail: String?,
    onSignedOut: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }
    val notificationHelper = remember { OrderNotificationService() }

    val viewModel: MarketViewModel = viewModel(
        key = currentUserId,
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY]) {
                    "APPLICATION_KEY missing from CreationExtras"
                }
                val databaseId = app.getString(R.string.firestore_database_id)
                val db = FirebaseFirestore.getInstance(databaseId)
                MarketViewModel(
                    repository = MarketRepository(db = db),
                    currentUserId = currentUserId,
                )
            }
        },
    )

    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    var currentTab by rememberSaveable { mutableStateOf(MarketTab.MARKET) }

    BackHandler(enabled = currentTab != MarketTab.MARKET) {
        currentTab = MarketTab.MARKET
    }

    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            when (event) {
                is MarketUiEvent.ShowMessage -> {
                    snackbarHostState.showSnackbar(event.message)
                }
                is MarketUiEvent.OpenExternalIntent -> {
                    val launched = notificationHelper.launchSafely(context, event.intent)
                    if (!launched) {
                        snackbarHostState.showSnackbar("No compatible app found to open notification link.")
                    } else {
                        snackbarHostState.showSnackbar(event.fallbackMessage)
                    }
                }
                is MarketUiEvent.CopyText -> {
                    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    clipboard.setPrimaryClip(ClipData.newPlainText(event.label, event.text))
                    snackbarHostState.showSnackbar(event.toastMessage)
                }
            }
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useNavRail = maxWidth >= 680.dp

        Scaffold(
            modifier = Modifier.fillMaxSize(),
            containerColor = MaterialTheme.colorScheme.background,
            contentWindowInsets = WindowInsets.safeDrawing,
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
            bottomBar = {
                if (!useNavRail) {
                    NavigationBar(
                        windowInsets = WindowInsets.navigationBars,
                        containerColor = MaterialTheme.colorScheme.surface,
                        tonalElevation = 0.dp,
                    ) {
                        MarketTab.entries.forEach { tab ->
                            val selected = currentTab == tab
                            NavigationBarItem(
                                selected = selected,
                                onClick = { currentTab = tab },
                                modifier = Modifier.testTag(tab.tag),
                                icon = {
                                    TabIconWithBadge(
                                        tab = tab,
                                        selected = selected,
                                        cartCount = uiState.cartItemCount,
                                    )
                                },
                                label = { Text(stringResource(tab.labelRes)) },
                            )
                        }
                    }
                }
            },
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
            ) {
                if (useNavRail) {
                    NavigationRail(
                        modifier = Modifier
                            .fillMaxHeight()
                            .statusBarsPadding(),
                        containerColor = MaterialTheme.colorScheme.surface,
                    ) {
                        Spacer(modifier = Modifier.width(8.dp))
                        MarketTab.entries.forEach { tab ->
                            val selected = currentTab == tab
                            NavigationRailItem(
                                selected = selected,
                                onClick = { currentTab = tab },
                                modifier = Modifier.testTag(tab.tag),
                                icon = {
                                    TabIconWithBadge(
                                        tab = tab,
                                        selected = selected,
                                        cartCount = uiState.cartItemCount,
                                    )
                                },
                                label = { Text(stringResource(tab.labelRes)) },
                            )
                        }
                    }
                }

                Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                    when (currentTab) {
                        MarketTab.MARKET -> MarketStoreScreen(
                            uiState = uiState,
                            onSearchChange = viewModel::updateSearchQuery,
                            onSelectCategory = viewModel::selectCategory,
                            onToggleInStockOnly = viewModel::toggleInStockOnly,
                            onSyncSheet = { viewModel.syncFromGoogleSheets() },
                            onAddToCart = viewModel::addToCart,
                            onDecrementCart = viewModel::decrementCart,
                            onOpenCart = { currentTab = MarketTab.CART },
                        )

                        MarketTab.CART -> CartCheckoutScreen(
                            uiState = uiState,
                            onIncrement = { line -> viewModel.addToCart(line.product) },
                            onDecrement = viewModel::decrementCart,
                            onRemove = viewModel::removeFromCart,
                            onClearCart = viewModel::clearCart,
                            onBrowseMarket = { currentTab = MarketTab.MARKET },
                            onNameChange = viewModel::updateCustomerName,
                            onPhoneChange = viewModel::updateCustomerPhone,
                            onFulfillmentChange = viewModel::updateFulfillmentType,
                            onAddressOrTimeChange = viewModel::updateAddressOrTime,
                            onNotesChange = viewModel::updateOrderNotes,
                            onSubmitOrder = viewModel::submitOrder,
                            onDismissConfirmation = viewModel::dismissOrderConfirmation,
                        )

                        MarketTab.MANAGE -> ManageInventoryScreen(
                            uiState = uiState,
                            userEmail = userEmail,
                            onSaveProduct = viewModel::saveProduct,
                            onDeleteProduct = viewModel::deleteProduct,
                            onAdjustStock = viewModel::adjustStock,
                            onCycleStockStatus = viewModel::cycleStockStatus,
                            onAdvanceOrderStatus = viewModel::advanceOrderStatus,
                            onSaveSettings = viewModel::saveSettings,
                            onSyncGoogleSheet = { url, tab -> viewModel.syncFromGoogleSheets(url, tab) },
                            onCopyInventoryCsv = viewModel::copyInventoryCsv,
                            onCopySchemaHeader = viewModel::copySchemaHeaderRow,
                            onCopyWebHtml = viewModel::copyWebConnectorHtml,
                            onSignOut = {
                                scope.launch {
                                    signOutUser(
                                        credentialManager = credentialManager,
                                        scope = scope,
                                        onSignOutComplete = onSignedOut,
                                    )
                                }
                            },
                        )
                    }

                    if (uiState.errorMessage != null) {
                        Surface(
                            modifier = Modifier.padding(16.dp),
                            shape = MaterialTheme.shapes.medium,
                            color = MaterialTheme.colorScheme.errorContainer,
                        ) {
                            Text(
                                text = uiState.errorMessage!!,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier.padding(12.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TabIconWithBadge(
    tab: MarketTab,
    selected: Boolean,
    cartCount: Int,
) {
    val icon = if (selected) tab.selectedIcon else tab.unselectedIcon
    if (tab == MarketTab.CART && cartCount > 0) {
        BadgedBox(
            badge = {
                Badge(
                    containerColor = MaterialTheme.colorScheme.secondary,
                    contentColor = MaterialTheme.colorScheme.onSecondary,
                ) {
                    Text(cartCount.toString())
                }
            }
        ) {
            Icon(imageVector = icon, contentDescription = stringResource(tab.labelRes))
        }
    } else {
        Icon(imageVector = icon, contentDescription = stringResource(tab.labelRes))
    }
}
