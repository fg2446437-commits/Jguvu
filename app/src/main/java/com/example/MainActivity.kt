package com.example

import android.content.Intent
import android.os.Bundle
import android.view.WindowManager
import androidx.fragment.app.FragmentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.data.network.LanForegroundService
import com.example.data.security.AppLockState
import com.example.ui.LanPulseApp
import com.example.ui.MessengerViewModel
import com.example.ui.theme.LanPulseTheme

class MainActivity : FragmentActivity() {

    private var deepLinkChatId by mutableStateOf<String?>(null)
    private var pendingCallAction by mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        deepLinkChatId = intent?.getStringExtra(LanForegroundService.EXTRA_CHAT_ID)
        pendingCallAction = intent?.getStringExtra(LanForegroundService.EXTRA_CALL_ACTION)
        enableEdgeToEdge()
        setContent {
            val viewModel: MessengerViewModel = viewModel()
            val appSettings by viewModel.appSettings.collectAsStateWithLifecycle()
            val lockState by viewModel.lockState.collectAsStateWithLifecycle()
            val securitySettings by viewModel.securitySettings.collectAsStateWithLifecycle()
            val lifecycleOwner = LocalLifecycleOwner.current

            DisposableEffect(lifecycleOwner) {
                val observer = LifecycleEventObserver { _, event ->
                    when (event) {
                        Lifecycle.Event.ON_STOP -> {
                            if (!isChangingConfigurations) {
                                viewModel.onAppBackgrounded()
                            }
                        }
                        Lifecycle.Event.ON_START -> {
                            viewModel.onAppForegrounded()
                        }
                        else -> Unit
                    }
                }
                lifecycleOwner.lifecycle.addObserver(observer)
                onDispose {
                    lifecycleOwner.lifecycle.removeObserver(observer)
                }
            }

            LaunchedEffect(lockState, securitySettings.isLockEnabled) {
                if (lockState != AppLockState.UNLOCKED || securitySettings.isLockEnabled) {
                    window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
                } else {
                    window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
                }
            }

            LanPulseTheme(
                darkTheme = appSettings.isDarkMode,
                fontSize = appSettings.fontSize,
                isBoldFont = appSettings.isBoldFont
            ) {
                LanPulseApp(
                    viewModel = viewModel,
                    deepLinkChatId = deepLinkChatId,
                    onDeepLinkConsumed = { deepLinkChatId = null },
                    pendingCallAction = pendingCallAction,
                    onCallActionConsumed = { pendingCallAction = null }
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        intent.getStringExtra(LanForegroundService.EXTRA_CHAT_ID)?.let { chatId ->
            deepLinkChatId = chatId
        }
        intent.getStringExtra(LanForegroundService.EXTRA_CALL_ACTION)?.let { action ->
            pendingCallAction = action
        }
    }
}
