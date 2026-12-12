package br.com.borges.financeiro

import android.Manifest
import android.os.Build
import android.os.Bundle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_WEAK
import androidx.biometric.BiometricManager.Authenticators.DEVICE_CREDENTIAL
import androidx.biometric.BiometricPrompt
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CreditCard
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import br.com.borges.financeiro.sync.SyncStatus
import br.com.borges.financeiro.ui.AppViewModel
import br.com.borges.financeiro.ui.FinanceiroTheme
import br.com.borges.financeiro.ui.screens.CardsScreen
import br.com.borges.financeiro.ui.screens.DashboardScreen
import br.com.borges.financeiro.ui.screens.InvoicesScreen
import br.com.borges.financeiro.ui.screens.LoginScreen
import br.com.borges.financeiro.ui.screens.MoreScreen
import br.com.borges.financeiro.ui.screens.MovementsScreen

private enum class Tab(val label: String, val icon: ImageVector) {
    HOME("Início", Icons.Default.Dashboard), INVOICES("Faturas", Icons.AutoMirrored.Filled.ReceiptLong),
    CARDS("Cartões", Icons.Default.CreditCard), MOVES("Fluxo", Icons.Default.SwapVert), MORE("Mais", Icons.Default.MoreHoriz),
}

class MainActivity : FragmentActivity() {
    private val vm: AppViewModel by viewModels()
    private var unlocked = mutableStateOf(false)
    private var backgroundAt = 0L

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        unlocked.value = savedInstanceState?.getBoolean("unlocked") ?: false
        val openInvoices = intent?.getStringExtra("open") == "invoices"
        setContent {
            val s by vm.session.collectAsStateWithLifecycle()
            FinanceiroTheme(s.theme) {
                // Bloqueia novamente se o app ficou mais de 1 min em segundo plano
                LifecycleEventEffect(Lifecycle.Event.ON_STOP) { backgroundAt = System.currentTimeMillis() }
                LifecycleEventEffect(Lifecycle.Event.ON_START) {
                    if (backgroundAt > 0 && System.currentTimeMillis() - backgroundAt > 60_000) unlocked.value = false
                }
                when {
                    !s.loggedIn -> LoginScreen(vm, s.server)
                    s.biometricLock && !unlocked.value -> LockScreen { authenticate() }
                    else -> MainShell(vm, if (openInvoices) Tab.INVOICES else Tab.HOME)
                }
            }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean("unlocked", unlocked.value)
    }

    private fun authenticate() {
        val allowed = BIOMETRIC_WEAK or DEVICE_CREDENTIAL
        if (BiometricManager.from(this).canAuthenticate(allowed) != BiometricManager.BIOMETRIC_SUCCESS) {
            unlocked.value = true; return // aparelho sem bloqueio configurado
        }
        val prompt = BiometricPrompt(this, mainExecutor, object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) { unlocked.value = true }
        })
        prompt.authenticate(BiometricPrompt.PromptInfo.Builder()
            .setTitle("Financeiro Pro").setSubtitle("Desbloqueie para ver suas finanças")
            .setAllowedAuthenticators(allowed).build())
    }
}

@Composable
private fun LockScreen(onUnlock: () -> Unit) {
    LaunchedEffect(Unit) { onUnlock() }
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Icon(Icons.Default.Lock, null, Modifier.size(56.dp), tint = MaterialTheme.colorScheme.primary)
            Text("Financeiro Pro bloqueado", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Button(onClick = onUnlock) { Text("Desbloquear") }
        }
    }
}

@Composable
private fun MainShell(vm: AppViewModel, start: Tab) {
    var tab by rememberSaveable { mutableStateOf(start) }
    var moveTab by rememberSaveable { mutableIntStateOf(0) }
    var morePage by rememberSaveable { mutableStateOf<String?>(null) }
    var newRequest by rememberSaveable { mutableIntStateOf(0) }
    val snack = remember { SnackbarHostState() }
    val status by vm.syncStatus.collectAsStateWithLifecycle()
    val data by vm.data.collectAsStateWithLifecycle()

    LaunchedEffect(Unit) { vm.messages.collect { snack.currentSnackbarData?.dismiss(); snack.showSnackbar(it) } }

    // Permissão de notificação (avisos de vencimento) no Android 13+
    val notifPerm = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    LaunchedEffect(Unit) { if (Build.VERSION.SDK_INT >= 33) notifPerm.launch(Manifest.permission.POST_NOTIFICATIONS) }

    val fabLabel = when (tab) {
        Tab.INVOICES -> "Nova fatura"; Tab.CARDS -> "Nova compra"
        Tab.MOVES -> when (moveTab) { 0 -> "Novo lançamento"; 1 -> "Nova receita"; 2 -> "Nova despesa"; else -> "Novo empréstimo" }
        Tab.MORE -> when (morePage) { "categories" -> "Nova categoria"; "salaries" -> "Novo salário"; "rules" -> "Nova regra"; else -> null }
        Tab.HOME -> null
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snack) },
        bottomBar = {
            NavigationBar {
                Tab.entries.forEach { t ->
                    NavigationBarItem(selected = tab == t, onClick = { if (tab == t && t == Tab.MORE) morePage = null; tab = t },
                        icon = { Icon(t.icon, null) }, label = { Text(t.label, maxLines = 1) })
                }
            }
        },
        floatingActionButton = {
            fabLabel?.let { ExtendedFloatingActionButton(onClick = { newRequest++ }, icon = { Icon(Icons.Default.Add, null) }, text = { Text(it) }) }
        },
    ) { padding ->
        val running = status is SyncStatus.Running
        PullToRefreshBox(isRefreshing = running, onRefresh = { vm.syncNow() }, modifier = Modifier.fillMaxSize()) {
            if (!data.loaded) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            } else when (tab) {
                Tab.HOME -> DashboardScreen(vm, padding) { f -> vm.invoiceFilter.value = f; tab = Tab.INVOICES }
                Tab.INVOICES -> InvoicesScreen(vm, padding, newRequest)
                Tab.CARDS -> CardsScreen(vm, padding, newRequest)
                Tab.MOVES -> MovementsScreen(vm, padding, moveTab, { moveTab = it }, newRequest)
                Tab.MORE -> MoreScreen(vm, padding, morePage, { morePage = it }, newRequest)
            }
            if (running && data.ledger.invoices.isEmpty() && data.ledger.cards.isEmpty()) {
                Column(Modifier.align(Alignment.Center).padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(Icons.Default.Sync, null, Modifier.size(40.dp), tint = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.height(12.dp))
                    Text((status as SyncStatus.Running).step, style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(12.dp))
                    LinearProgressIndicator()
                }
            }
        }
    }
}

