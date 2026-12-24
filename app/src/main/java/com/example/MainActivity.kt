package com.example

import android.Manifest
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountBalanceWallet
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.EventAvailable
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.Warehouse
import androidx.compose.material.icons.rounded.WindPower
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.example.auth.AuthScreen
import com.example.data.AppPreferencesStore
import com.example.data.TurbineWorkRepository
import com.example.model.ApprovalStatus
import com.example.model.approvalNotificationKey
import com.example.model.countPendingExpenseTabBadges
import com.example.notifications.AttendanceNotificationHelper
import com.example.telegram.TelegramDailyDispatcher
import com.example.ui.AttendanceScreen
import com.example.ui.ExpenseReportsScreen
import com.example.ui.InventoryScreen
import com.example.ui.OverviewScreen
import com.example.ui.PendingAssignmentScreen
import com.example.ui.ProfileScreen
import com.example.ui.ProjectDetailScreen
import com.example.ui.ProjectDetailViewModel
import com.example.ui.ProjectsViewModel
import com.example.ui.TrashScreen
import com.example.ui.theme.AvanceWtgTheme
import com.example.ui.theme.ThemeMode
import com.example.update.ApkDownloadState
import com.example.update.ApkUpdateDownloader
import com.example.update.formatApkBytesMb
import com.example.update.readInstalledAppPackageInfo
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore
import java.util.Locale

const val ROUTE_OVERVIEW = "overview"
const val ROUTE_ATTENDANCE = "attendance"
const val ROUTE_PROFILE = "profile"
const val ROUTE_TRASH = "trash"
const val ROUTE_INVENTORY = "inventory"
const val ROUTE_EXPENSE_REPORTS = "expense_reports"
const val ROUTE_PROJECT_DETAIL = "project/{projectId}"

class MainActivity : ComponentActivity() {
  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    enableEdgeToEdge()
    setContent {
      val context = LocalContext.current
      val preferencesStore = remember(context) { AppPreferencesStore(context) }
      val themeMode by preferencesStore.themeMode.collectAsStateWithLifecycle(initialValue = ThemeMode.SYSTEM)
      AvanceWtgTheme(themeMode = themeMode) {
        AppNavigation(preferencesStore = preferencesStore)
      }
    }
  }
}

@Composable
fun AppNavigation(preferencesStore: AppPreferencesStore) {
  var currentUser by remember { mutableStateOf(Firebase.auth.currentUser) }

  DisposableEffect(Unit) {
    val listener = FirebaseAuth.AuthStateListener { auth ->
      currentUser = auth.currentUser
    }
    Firebase.auth.addAuthStateListener(listener)
    onDispose {
      Firebase.auth.removeAuthStateListener(listener)
    }
  }

  val user = currentUser
  if (user == null) {
    AuthScreen(
      onAuthSuccess = {
        currentUser = Firebase.auth.currentUser
      },
    )
  } else {
    val uid = user.uid
    val emailLower = user.email?.trim()?.lowercase(Locale.ROOT).orEmpty()
    val displayName = user.displayName.orEmpty()
    val photoUrl = user.photoUrl?.toString().orEmpty()
    key(uid) {
      AuthenticatedAppNav(
        preferencesStore = preferencesStore,
        currentUserId = uid,
        currentUserEmail = emailLower,
        userDisplayName = displayName,
        userPhotoUrl = photoUrl,
      )
    }
  }
}

@Composable
private fun AuthenticatedAppNav(
  preferencesStore: AppPreferencesStore,
  currentUserId: String,
  currentUserEmail: String,
  userDisplayName: String,
  userPhotoUrl: String,
) {
  val navController = rememberNavController()
  val navBackStackEntry by navController.currentBackStackEntryAsState()
  val currentRoute = navBackStackEntry?.destination?.route

  val projectsViewModel: ProjectsViewModel = viewModel(
    key = currentUserId,
    factory = viewModelFactory {
      initializer {
        val app = checkNotNull(this[APPLICATION_KEY]) {
          "APPLICATION_KEY missing from CreationExtras"
        }
        val db = FirebaseFirestore.getInstance(app.getString(R.string.firestore_database_id))
        ProjectsViewModel(
          repository = TurbineWorkRepository(db),
          preferencesStore = preferencesStore,
          currentUserId = currentUserId,
          currentUserEmail = currentUserEmail,
          currentUserDisplayName = userDisplayName,
        )
      }
    },
  )

  val context = LocalContext.current
  val lifecycleOwner = LocalLifecycleOwner.current
  val capabilities by projectsViewModel.effectiveCapabilities.collectAsStateWithLifecycle()
  val allApprovalRequests by projectsViewModel.allApprovalRequestsState.collectAsStateWithLifecycle()
  val notifiedApprovalKeys by projectsViewModel.notifiedApprovalKeys.collectAsStateWithLifecycle()
  val allAttendanceForReminders by projectsViewModel.allAttendanceState.collectAsStateWithLifecycle()
  val workerProfilesForReminders by projectsViewModel.workerProfilesState.collectAsStateWithLifecycle()
  val policiesForReminders by projectsViewModel.overtimePolicyByProject.collectAsStateWithLifecycle()
  val selectedAttProjForReminders by projectsViewModel.selectedAttendanceProjectId.collectAsStateWithLifecycle()
  val reminderConfig by projectsViewModel.attendanceReminderConfig.collectAsStateWithLifecycle()
  val appReleaseInfo by projectsViewModel.appReleaseInfo.collectAsStateWithLifecycle()
  val dismissedReleaseKey by projectsViewModel.dismissedAppReleaseKey.collectAsStateWithLifecycle()
  val completedReleaseKey by projectsViewModel.completedAppReleaseKey.collectAsStateWithLifecycle()
  val workspaceExpenseSettings by projectsViewModel.workspaceExpenseSettings.collectAsStateWithLifecycle()
  val expenseAuthorizations by projectsViewModel.expenseAuthorizationsState.collectAsStateWithLifecycle()
  val expenseAdvances by projectsViewModel.expenseAdvancesState.collectAsStateWithLifecycle()
  val isExpenseSectionVisible = workspaceExpenseSettings.canAccessExpenseModuleFor(currentUserEmail)
  val isSpecialTrayUser = workspaceExpenseSettings.isSpecialExpenseTrayUser(currentUserEmail)
  val expenseTabBadgeCount = remember(currentUserEmail, workspaceExpenseSettings, expenseAuthorizations, expenseAdvances) {
    countPendingExpenseTabBadges(
      userEmail = currentUserEmail,
      settings = workspaceExpenseSettings,
      authorizations = expenseAuthorizations,
      advances = expenseAdvances,
    )
  }
  var notifiedAdvanceRejKeys by remember(currentUserId) { mutableStateOf(emptySet<String>()) }
  var installedAppInfo by remember { mutableStateOf(readInstalledAppPackageInfo(context)) }
  val apkDownloadState by ApkUpdateDownloader.state.collectAsStateWithLifecycle()
  val inventoryItems by projectsViewModel.inventoryItemsState.collectAsStateWithLifecycle()
  val showBottomBar = currentRoute in setOf(ROUTE_OVERVIEW, ROUTE_ATTENDANCE, ROUTE_PROFILE) ||
    (isExpenseSectionVisible && currentRoute == ROUTE_EXPENSE_REPORTS) ||
    (capabilities.hasBodegaNavTab && currentRoute == ROUTE_INVENTORY)

  val notificationPermissionLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.RequestPermission(),
  ) { _ -> }

  LaunchedEffect(currentUserId) {
    AttendanceNotificationHelper.ensureChannel(context)
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
      !AttendanceNotificationHelper.hasNotificationPermission(context)
    ) {
      notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
    }
    projectsViewModel.ensureEmailOutboxInitialized(context.applicationContext)
  }

  DisposableEffect(lifecycleOwner, projectsViewModel, context) {
    val observer = LifecycleEventObserver { _, event ->
      if (event == Lifecycle.Event.ON_RESUME) {
        installedAppInfo = readInstalledAppPackageInfo(context)
        projectsViewModel.syncInstalledAppUpdateStatus(context)
      }
    }
    lifecycleOwner.lifecycle.addObserver(observer)
    onDispose {
      lifecycleOwner.lifecycle.removeObserver(observer)
    }
  }

  LaunchedEffect(appReleaseInfo) {
    installedAppInfo = readInstalledAppPackageInfo(context)
    projectsViewModel.syncInstalledAppUpdateStatus(context)
  }

  LaunchedEffect(capabilities.isNonCorporateAdmin) {
    if (capabilities.isNonCorporateAdmin) {
      TelegramDailyDispatcher.scheduleNext22hJob(context)
    }
  }

  LaunchedEffect(
    capabilities,
    allAttendanceForReminders,
    allApprovalRequests,
    workerProfilesForReminders,
    policiesForReminders,
    selectedAttProjForReminders,
    reminderConfig,
  ) {
    projectsViewModel.syncAttendanceReminders(context)
  }

  LaunchedEffect(allApprovalRequests, notifiedApprovalKeys, currentUserEmail) {
    val cleanEmail = currentUserEmail.trim().lowercase(Locale.ROOT)
    if (cleanEmail.isBlank()) return@LaunchedEffect
    val pendingToNotify = allApprovalRequests.filter { req ->
      req.requesterEmail.equals(cleanEmail, ignoreCase = true) &&
        req.resolvedStatus != ApprovalStatus.PENDING &&
        approvalNotificationKey(req) !in notifiedApprovalKeys
    }
    if (pendingToNotify.isNotEmpty()) {
      if (AttendanceNotificationHelper.hasNotificationPermission(context)) {
        AttendanceNotificationHelper.notifyApprovalResolutions(context, pendingToNotify)
        projectsViewModel.markApprovalNotificationsDispatched(pendingToNotify.map(::approvalNotificationKey))
      }
    }
  }

  LaunchedEffect(expenseAdvances, currentUserEmail) {
    val cleanEmail = currentUserEmail.trim().lowercase(Locale.ROOT)
    if (cleanEmail.isBlank()) return@LaunchedEffect
    val toNotify = expenseAdvances.filter { adv ->
      adv.resolvedStatus.isRejected &&
        adv.unreadRejectionForEmails.any { it.equals(cleanEmail, ignoreCase = true) } &&
        "${adv.id}_${adv.resolvedStatus.name}_${adv.requestedAtMillis}" !in notifiedAdvanceRejKeys
    }
    if (toNotify.isNotEmpty() && AttendanceNotificationHelper.hasNotificationPermission(context)) {
      AttendanceNotificationHelper.notifyAdvanceRejections(context, toNotify)
      notifiedAdvanceRejKeys = notifiedAdvanceRejKeys + toNotify.map {
        "${it.id}_${it.resolvedStatus.name}_${it.requestedAtMillis}"
      }
    }
  }

  if (capabilities.isWorkspaceLoading) {
    Surface(
      color = MaterialTheme.colorScheme.background,
      modifier = Modifier.fillMaxSize(),
    ) {
      Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.Center,
      ) {
        CircularProgressIndicator()
      }
    }
    return
  }

  if (!capabilities.hasWorkspaceAccess) {
    PendingAssignmentScreen(
      viewModel = projectsViewModel,
      userEmail = currentUserEmail,
      userDisplayName = userDisplayName,
    )
    return
  }

  LaunchedEffect(capabilities.canSeeProjectsTab, currentRoute) {
    if (!capabilities.canSeeProjectsTab &&
      currentRoute in setOf(ROUTE_OVERVIEW, ROUTE_TRASH, ROUTE_PROJECT_DETAIL)
    ) {
      navController.navigate(ROUTE_ATTENDANCE) {
        popUpTo(ROUTE_ATTENDANCE) { inclusive = true }
        launchSingleTop = true
      }
    }
  }

  LaunchedEffect(isExpenseSectionVisible, currentRoute) {
    if (!isExpenseSectionVisible && currentRoute == ROUTE_EXPENSE_REPORTS) {
      navController.navigate(ROUTE_PROFILE) {
        popUpTo(ROUTE_PROFILE) { inclusive = true }
        launchSingleTop = true
      }
    }
  }

  val navigateTopTab: (String) -> Unit = { route ->
    navController.navigate(route) {
      popUpTo(navController.graph.findStartDestination().id) {
        saveState = true
      }
      launchSingleTop = true
      restoreState = true
    }
  }

  Scaffold(
    contentWindowInsets = WindowInsets.safeDrawing,
    bottomBar = {
      if (showBottomBar) {
        NavigationBar(
          containerColor = MaterialTheme.colorScheme.surface,
        ) {
          if (capabilities.canSeeProjectsTab) {
            NavigationBarItem(
              selected = currentRoute == ROUTE_OVERVIEW,
              onClick = { navigateTopTab(ROUTE_OVERVIEW) },
              icon = { Icon(Icons.Rounded.WindPower, contentDescription = "Proyectos") },
              label = { Text("Proyectos") },
              modifier = Modifier.testTag("nav_overview"),
            )
          }
          NavigationBarItem(
            selected = currentRoute == ROUTE_ATTENDANCE,
            onClick = { navigateTopTab(ROUTE_ATTENDANCE) },
            icon = { Icon(Icons.Rounded.EventAvailable, contentDescription = "Asistencia") },
            label = { Text("Asistencia") },
            modifier = Modifier.testTag("nav_attendance"),
          )
          if (capabilities.hasBodegaNavTab) {
            NavigationBarItem(
              selected = currentRoute == ROUTE_INVENTORY,
              onClick = { navigateTopTab(ROUTE_INVENTORY) },
              icon = { Icon(Icons.Rounded.Warehouse, contentDescription = "Bodega") },
              label = { Text("Bodega") },
              modifier = Modifier.testTag("nav_inventory"),
            )
          }
          if (isExpenseSectionVisible) {
            NavigationBarItem(
              selected = currentRoute == ROUTE_EXPENSE_REPORTS,
              onClick = { navigateTopTab(ROUTE_EXPENSE_REPORTS) },
              icon = {
                BadgedBox(
                  badge = {
                    if (expenseTabBadgeCount > 0) {
                      Badge { Text(expenseTabBadgeCount.toString()) }
                    }
                  },
                ) {
                  Icon(
                    imageVector = Icons.Rounded.AccountBalanceWallet,
                    contentDescription = if (isSpecialTrayUser && !capabilities.canSeeProjectsTab) "Bandeja" else "Gastos",
                  )
                }
              },
              label = {
                Text(
                  text = if (isSpecialTrayUser && !capabilities.canSeeProjectsTab) "Bandeja" else "Gastos",
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                )
              },
              modifier = Modifier.testTag("nav_expenses"),
            )
          }
          NavigationBarItem(
            selected = currentRoute == ROUTE_PROFILE,
            onClick = { navigateTopTab(ROUTE_PROFILE) },
            icon = { Icon(Icons.Rounded.Person, contentDescription = "Perfil") },
            label = { Text("Perfil") },
            modifier = Modifier.testTag("nav_profile"),
          )
        }
      }
    },
  ) { innerPadding ->
    Column(
      modifier = Modifier
        .fillMaxSize()
        .padding(innerPadding)
        .consumeWindowInsets(innerPadding),
    ) {
      val activePreview = capabilities.activePreview
      if (capabilities.isPreviewActive && activePreview != null) {
        Surface(
          color = MaterialTheme.colorScheme.tertiaryContainer,
          border = BorderStroke(1.dp, MaterialTheme.colorScheme.tertiary.copy(alpha = 0.45f)),
          modifier = Modifier
            .fillMaxWidth()
            .testTag("role_preview_banner"),
        ) {
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .padding(horizontal = 12.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
          ) {
            Row(
              modifier = Modifier.weight(1f),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
              Icon(
                imageVector = Icons.Rounded.SwapHoriz,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onTertiaryContainer,
                modifier = Modifier.size(18.dp),
              )
              Text(
                text = "Probando: ${activePreview.label}",
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.onTertiaryContainer,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
              TextButton(
                onClick = { projectsViewModel.cycleRolePreview() },
                modifier = Modifier.testTag("cycle_role_preview_button"),
              ) {
                Text("Rotar")
              }
              TextButton(
                onClick = { projectsViewModel.setRolePreview(null) },
                modifier = Modifier.testTag("exit_role_preview_button"),
              ) {
                Icon(Icons.Rounded.Close, contentDescription = "Salir de vista previa", modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(2.dp))
                Text("Salir")
              }
            }
          }
        }
      }

      val availableRelease = appReleaseInfo?.takeIf { rel ->
        rel.shouldShowPrompt(
          installedVersionCode = installedAppInfo.versionCode,
          installedVersionName = installedAppInfo.versionName,
          completedReleaseKey = completedReleaseKey,
          dismissedReleaseKey = dismissedReleaseKey,
        )
      }
      if (availableRelease != null) {
        Surface(
          color = MaterialTheme.colorScheme.primaryContainer,
          border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)),
          modifier = Modifier
            .fillMaxWidth()
            .testTag("app_update_banner"),
        ) {
          Column(
            modifier = Modifier
              .fillMaxWidth()
              .padding(horizontal = 12.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
          ) {
            Row(
              modifier = Modifier.fillMaxWidth(),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              Icon(
                imageVector = Icons.Rounded.SystemUpdate,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier.size(20.dp),
              )
              Column(modifier = Modifier.weight(1f)) {
                Text(
                  text = if (availableRelease.mandatory) {
                    "Actualización obligatoria · v${availableRelease.latestVersionName}"
                  } else {
                    "Nueva actualización · v${availableRelease.latestVersionName}"
                  },
                  style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                  color = MaterialTheme.colorScheme.onPrimaryContainer,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                )
                if (availableRelease.releaseNotes.isNotBlank()) {
                  Text(
                    text = availableRelease.releaseNotes,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                  )
                }
              }
              when (val dl = apkDownloadState) {
                is ApkDownloadState.Downloading -> {
                  TextButton(
                    onClick = {
                      projectsViewModel.noteUpdateInstallInitiated(context, availableRelease)
                      ApkUpdateDownloader.openInBrowser(context, availableRelease.apkDownloadUrl)
                    },
                    modifier = Modifier.testTag("app_update_downloading_button"),
                  ) {
                    Text(
                      text = dl.progressPercent?.let { "$it%" } ?: "Descargando…",
                      fontWeight = FontWeight.Bold,
                    )
                  }
                }
                is ApkDownloadState.Completed -> {
                  TextButton(
                    onClick = {
                      projectsViewModel.noteUpdateInstallInitiated(context, availableRelease)
                      ApkUpdateDownloader.installApk(context, dl.file)
                    },
                    modifier = Modifier.testTag("app_update_install_button"),
                  ) {
                    Text("Instalar", fontWeight = FontWeight.Bold)
                  }
                }
                else -> {
                  TextButton(
                    onClick = {
                      projectsViewModel.noteUpdateInstallInitiated(context, availableRelease)
                      ApkUpdateDownloader.startDownload(
                        context = context,
                        url = availableRelease.apkDownloadUrl,
                        versionName = availableRelease.latestVersionName,
                        releaseKey = availableRelease.releaseKey(),
                      )
                    },
                    modifier = Modifier.testTag("app_update_download_button"),
                  ) {
                    Text("Descargar", fontWeight = FontWeight.Bold)
                  }
                }
              }
              if (!availableRelease.mandatory) {
                IconButton(
                  onClick = { projectsViewModel.dismissAppRelease(availableRelease) },
                  modifier = Modifier
                    .size(36.dp)
                    .testTag("app_update_dismiss_button"),
                ) {
                  Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = "Ocultar aviso de actualización",
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.size(18.dp),
                  )
                }
              }
            }

            when (val dl = apkDownloadState) {
              is ApkDownloadState.Downloading -> {
                val pct = dl.progressPercent
                if (pct != null) {
                  LinearProgressIndicator(
                    progress = { (pct / 100f).coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth(),
                  )
                } else {
                  LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                }
                val bytesLabel = buildString {
                  if (dl.downloadedBytes > 0L) append(formatApkBytesMb(dl.downloadedBytes))
                  if (dl.totalBytes > 0L) append(" / ${formatApkBytesMb(dl.totalBytes)}")
                }
                Text(
                  text = listOfNotNull(
                    pct?.let { "Descargando APK: $it%" } ?: "Descargando APK…",
                    bytesLabel.takeIf { it.isNotBlank() },
                  ).joinToString(" · "),
                  style = MaterialTheme.typography.labelSmall,
                  color = MaterialTheme.colorScheme.onPrimaryContainer,
                )
              }
              is ApkDownloadState.Completed -> {
                if (dl.packageMismatch) {
                  Text(
                    text = "El APK descargado corresponde a otra app distinta y no coincide con esta instalación.",
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.error,
                  )
                }
                Row(
                  modifier = Modifier.fillMaxWidth(),
                  horizontalArrangement = Arrangement.SpaceBetween,
                  verticalAlignment = Alignment.CenterVertically,
                ) {
                  Text(
                    text = dl.archiveVersionCode?.let { code ->
                      val vLabel = dl.archiveVersionName.ifBlank { availableRelease.latestVersionName }
                      "APK listo (v$vLabel · cód. $code). Toca Instalar o Ya actualicé si ya la instalaste."
                    } ?: "Descarga completa. Si no se abrió el instalador, toca Instalar.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.weight(1f),
                  )
                  TextButton(
                    onClick = { projectsViewModel.markAppReleaseCompleted(availableRelease) },
                    modifier = Modifier.testTag("app_update_mark_installed_button"),
                  ) {
                    Text("Ya actualicé")
                  }
                  TextButton(
                    onClick = {
                      projectsViewModel.noteUpdateInstallInitiated(context, availableRelease)
                      ApkUpdateDownloader.openDownloads(context)
                    },
                    modifier = Modifier.testTag("app_update_open_downloads_button"),
                  ) {
                    Text("Descargas")
                  }
                  TextButton(
                    onClick = {
                      projectsViewModel.noteUpdateInstallInitiated(context, availableRelease)
                      ApkUpdateDownloader.openInBrowser(context, availableRelease.apkDownloadUrl)
                    },
                  ) {
                    Text("Enlace")
                  }
                }
              }
              is ApkDownloadState.Failed -> {
                Row(
                  modifier = Modifier.fillMaxWidth(),
                  horizontalArrangement = Arrangement.SpaceBetween,
                  verticalAlignment = Alignment.CenterVertically,
                ) {
                  Text(
                    text = dl.reason,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.weight(1f),
                  )
                  TextButton(
                    onClick = {
                      projectsViewModel.noteUpdateInstallInitiated(context, availableRelease)
                      ApkUpdateDownloader.openInBrowser(context, availableRelease.apkDownloadUrl)
                    },
                  ) {
                    Text("Navegador")
                  }
                }
              }
              ApkDownloadState.Idle -> Unit
            }
          }
        }
      }

      NavHost(
        navController = navController,
        startDestination = ROUTE_ATTENDANCE,
        modifier = Modifier.weight(1f),
      ) {
      composable(ROUTE_OVERVIEW) {
        OverviewScreen(
          viewModel = projectsViewModel,
          currentUserId = currentUserId,
          currentUserEmail = currentUserEmail,
          inventoryCount = inventoryItems.size,
          onOpenProject = { projectId ->
            navController.navigate("project/$projectId")
          },
          onOpenInventory = {
            navController.navigate(ROUTE_INVENTORY)
          },
        )
      }
      composable(ROUTE_ATTENDANCE) {
        AttendanceScreen(
          viewModel = projectsViewModel,
          currentUserId = currentUserId,
          currentUserEmail = currentUserEmail,
        )
      }
      composable(ROUTE_PROFILE) {
        ProfileScreen(
          viewModel = projectsViewModel,
          userDisplayName = userDisplayName,
          userEmail = currentUserEmail,
          userPhotoUrl = userPhotoUrl,
          userId = currentUserId,
          onOpenTrash = { navController.navigate(ROUTE_TRASH) },
          onOpenExpenseReports = { navController.navigate(ROUTE_EXPENSE_REPORTS) },
        )
      }
      composable(ROUTE_EXPENSE_REPORTS) {
        ExpenseReportsScreen(
          viewModel = projectsViewModel,
          userDisplayName = userDisplayName,
          userEmail = currentUserEmail,
          userId = currentUserId,
          isRootTab = isExpenseSectionVisible,
          onNavigateBack = { navController.popBackStack() },
        )
      }
      composable(ROUTE_INVENTORY) {
        InventoryScreen(
          viewModel = projectsViewModel,
          currentUserId = currentUserId,
          currentUserEmail = currentUserEmail,
          isRootTab = capabilities.hasBodegaNavTab,
          onNavigateBack = { navController.popBackStack() },
        )
      }
      composable(ROUTE_TRASH) {
        TrashScreen(
          viewModel = projectsViewModel,
          currentUserId = currentUserId,
          currentUserEmail = currentUserEmail,
          onNavigateBack = { navController.popBackStack() },
        )
      }
      composable(
        route = ROUTE_PROJECT_DETAIL,
        arguments = listOf(navArgument("projectId") { type = NavType.StringType }),
      ) { backStackEntry ->
        val projectId = backStackEntry.arguments?.getString("projectId") ?: return@composable
        val detailViewModel: ProjectDetailViewModel = viewModel(
          key = "${currentUserId}_$projectId",
          factory = viewModelFactory {
            initializer {
              val app = checkNotNull(this[APPLICATION_KEY]) {
                "APPLICATION_KEY missing from CreationExtras"
              }
              val db = FirebaseFirestore.getInstance(app.getString(R.string.firestore_database_id))
              ProjectDetailViewModel(
                repository = TurbineWorkRepository(db),
                preferencesStore = preferencesStore,
                currentUserId = currentUserId,
                currentUserEmail = currentUserEmail,
                projectId = projectId,
              )
            }
          },
        )
        ProjectDetailScreen(
          viewModel = detailViewModel,
          currentUserId = currentUserId,
          currentUserEmail = currentUserEmail,
          onNavigateBack = { navController.popBackStack() },
          onOpenProjectAttendance = { projId ->
            projectsViewModel.selectAttendanceProject(projId)
            navController.navigate(ROUTE_ATTENDANCE) {
              if (capabilities.canSeeProjectsTab) {
                popUpTo(navController.graph.findStartDestination().id) {
                  saveState = true
                }
              } else {
                popUpTo(ROUTE_ATTENDANCE) {
                  saveState = true
                }
              }
              launchSingleTop = true
            }
          },
          effectiveRoleOverride = capabilities.activePreview?.simulatedRole,
          isPlatinumOverride = capabilities.isPlatinumEffective,
          effectiveAdminTierOverride = capabilities.effectiveAdminTier,
        )
      }
    }
    }
  }
}
