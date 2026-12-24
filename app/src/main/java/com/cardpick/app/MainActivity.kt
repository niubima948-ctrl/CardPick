package com.cardpick.app

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.KeyEvent
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.core.content.ContextCompat
import com.cardpick.app.data.AppLocaleHelper
import com.cardpick.app.data.AppStrings
import com.cardpick.app.data.AppThemeMode
import com.cardpick.app.ui.CardPickColorSchemes
import com.cardpick.app.ui.CardPickScreen
import com.cardpick.app.ui.CardPickViewModel
import com.cardpick.app.ui.ExpressiveShapes
import com.cardpick.app.ui.ExpressiveTypography
import com.cardpick.app.ui.LocalCardPickColors
import com.cardpick.app.ui.buildCardPickExtendedColors

class MainActivity : ComponentActivity() {

    private val vm: CardPickViewModel by viewModels()

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(AppLocaleHelper.wrapContext(newBase))
    }

    private val mediaReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                UsbManager.ACTION_USB_DEVICE_ATTACHED -> vm.onUsbAttached()
                Intent.ACTION_MEDIA_MOUNTED -> vm.onMediaMounted()
                UsbManager.ACTION_USB_DEVICE_DETACHED -> vm.onUsbDeviceDetached()
                Intent.ACTION_MEDIA_EJECT -> vm.onSystemMediaRemoved(isEject = true)
                Intent.ACTION_MEDIA_UNMOUNTED,
                Intent.ACTION_MEDIA_REMOVED,
                Intent.ACTION_MEDIA_BAD_REMOVAL -> vm.onSystemMediaRemoved(isEject = false)
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        AppStrings.init(applicationContext)
        if (savedInstanceState == null) {
            handleUsbAttachIntent(intent)
        }
        enableEdgeToEdge()
        setContent {
            val chromeSettingsFlow = remember(vm) {
                vm.uiState
                    .map { Triple(it.settings.themeMode, it.settings.keepScreenOn, it.settings.enableHapticFeedback) }
                    .distinctUntilChanged()
            }
            val chromeSettings by chromeSettingsFlow.collectAsState(
                initial = vm.uiState.value.settings.let {
                    Triple(it.themeMode, it.keepScreenOn, it.enableHapticFeedback)
                }
            )
            val (themeMode, keepScreenOn, enableHapticFeedback) = chromeSettings
            val currentConfig = LocalConfiguration.current
            val currentLanguage = remember(currentConfig) {
                AppLocaleHelper.getCurrentLanguage(this@MainActivity)
            }
            DisposableEffect(keepScreenOn) {
                if (keepScreenOn) {
                    window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                } else {
                    window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                }
                onDispose {
                    window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                }
            }
            val systemHaptic = LocalHapticFeedback.current
            val effectiveHaptic = remember(systemHaptic, enableHapticFeedback) {
                if (enableHapticFeedback) {
                    systemHaptic
                } else {
                    object : HapticFeedback {
                        override fun performHapticFeedback(hapticFeedbackType: HapticFeedbackType) = Unit
                    }
                }
            }
            CompositionLocalProvider(LocalHapticFeedback provides effectiveHaptic) {
                CardPickTheme(themeMode = themeMode) {
                    val dirLauncher = rememberLauncherForActivityResult(
                        contract = ActivityResultContracts.OpenDocumentTree()
                    ) { uri ->
                        if (uri != null) {
                            val rwFlags = Intent.FLAG_GRANT_READ_URI_PERMISSION or
                                Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                            runCatching {
                                contentResolver.takePersistableUriPermission(uri, rwFlags)
                            }.onFailure {
                                runCatching {
                                    contentResolver.takePersistableUriPermission(
                                        uri,
                                        Intent.FLAG_GRANT_READ_URI_PERMISSION
                                    )
                                }
                            }
                            vm.onDirectorySelected(uri)
                        }
                    }

                    CardPickScreen(
                        viewModel = vm,
                        currentLanguage = currentLanguage,
                        onChangeLanguage = { lang ->
                            AppLocaleHelper.applyLanguage(this@MainActivity, lang)
                        },
                        onPickDirectory = { dirLauncher.launch(null) },
                        onRequestAllFilesAccess = { openAllFilesAccessSettings() }
                    )
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleUsbAttachIntent(intent)
    }

    private fun handleUsbAttachIntent(intent: Intent?) {
        if (intent?.action != UsbManager.ACTION_USB_DEVICE_ATTACHED) return
        val device: UsbDevice? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableExtra(UsbManager.EXTRA_DEVICE, UsbDevice::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent.getParcelableExtra(UsbManager.EXTRA_DEVICE)
        }
        intent.action = null
        if (device != null) {
            vm.onUsbAttached(fromIntent = true)
        }
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        return when (keyCode) {
            KeyEvent.KEYCODE_VOLUME_UP -> if (vm.handleVolumeKey(-1)) true else super.onKeyDown(keyCode, event)
            KeyEvent.KEYCODE_VOLUME_DOWN -> if (vm.handleVolumeKey(1)) true else super.onKeyDown(keyCode, event)
            else -> super.onKeyDown(keyCode, event)
        }
    }

    override fun onStart() {
        super.onStart()
        val mediaFilter = IntentFilter().apply {
            addAction(Intent.ACTION_MEDIA_MOUNTED)
            addAction(Intent.ACTION_MEDIA_UNMOUNTED)
            addAction(Intent.ACTION_MEDIA_EJECT)
            addAction(Intent.ACTION_MEDIA_REMOVED)
            addAction(Intent.ACTION_MEDIA_BAD_REMOVAL)
            addDataScheme("file")
        }
        ContextCompat.registerReceiver(this, mediaReceiver, mediaFilter, ContextCompat.RECEIVER_EXPORTED)

        val usbFilter = IntentFilter().apply {
            addAction(UsbManager.ACTION_USB_DEVICE_ATTACHED)
            addAction(UsbManager.ACTION_USB_DEVICE_DETACHED)
        }
        ContextCompat.registerReceiver(this, mediaReceiver, usbFilter, ContextCompat.RECEIVER_EXPORTED)
    }

    override fun onResume() {
        super.onResume()
        vm.checkAutoDetect(forceReload = false)
        vm.refreshImportedStatus()
        vm.onAppResumed()
    }

    override fun onStop() {
        super.onStop()
        vm.onAppBackgrounded()
        runCatching { unregisterReceiver(mediaReceiver) }
    }

    private fun openAllFilesAccessSettings() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val intent = Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION).apply {
                data = Uri.parse("package:$packageName")
            }
            runCatching { startActivity(intent) }.onFailure {
                startActivity(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION))
            }
        }
    }
}

@Composable
internal fun CardPickTheme(
    themeMode: AppThemeMode = AppThemeMode.SYSTEM,
    content: @Composable () -> Unit
) {
    val darkTheme = when (themeMode) {
        AppThemeMode.SYSTEM -> isSystemInDarkTheme()
        AppThemeMode.LIGHT -> false
        AppThemeMode.DARK -> true
    }
    val colorScheme = if (darkTheme) {
        CardPickColorSchemes.Dark
    } else {
        CardPickColorSchemes.Light
    }
    val extendedColors = remember(darkTheme) {
        buildCardPickExtendedColors(darkTheme = darkTheme)
    }
    CompositionLocalProvider(LocalCardPickColors provides extendedColors) {
        MaterialExpressiveTheme(
            colorScheme = colorScheme,
            motionScheme = MotionScheme.expressive(),
            typography = ExpressiveTypography,
            shapes = ExpressiveShapes,
            content = content
        )
    }
}
