package com.example.data.network

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.Person
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.data.LanAppContainer
import com.example.data.audio.CustomToneConfig
import com.example.data.local.MessageEntity
import com.example.data.security.SecurityWatchdogAlert
import com.example.data.security.WatchdogSeverity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

class LanForegroundService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var statusObserverJob: Job? = null
    private var incomingAlertJob: Job? = null
    private var callObserverJob: Job? = null
    private var securityAlertJob: Job? = null

    private lateinit var container: LanAppContainer

    override fun onCreate() {
        super.onCreate()
        container = LanAppContainer.getInstance(this)
        createNotificationChannels()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP_SERVICE -> {
                container.callManager.endCurrentCall()
                container.networkService.stop()
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
                return START_NOT_STICKY
            }

            ACTION_DECLINE_CALL -> {
                container.callManager.rejectIncomingCall()
                cancelCallNotifications()
                return START_STICKY
            }

            ACTION_HANGUP_CALL -> {
                container.callManager.endCurrentCall()
                cancelCallNotifications()
                return START_STICKY
            }
        }

        val initialNotification = buildOngoingNotification(
            onlineCount = 0,
            localIp = container.connectivityMonitor.connectionInfo.value.localIp
        )
        ServiceCompat.startForeground(
            this,
            SERVICE_NOTIFICATION_ID,
            initialNotification,
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE
            } else {
                0
            }
        )

        container.networkService.start()
        observeNetworkStatusForNotification()
        observeIncomingMessagesForAlerts()
        observeCallStateForNotifications()

        return START_STICKY
    }

    private fun observeNetworkStatusForNotification() {
        statusObserverJob?.cancel()
        statusObserverJob = serviceScope.launch {
            combine(
                container.database.peerDao().observeAllPeers(),
                container.connectivityMonitor.connectionInfo
            ) { peers, connInfo ->
                peers.count { it.isOnline } to connInfo.localIp
            }.collect { (onlineCount, localIp) ->
                if (canPostNotifications()) {
                    val manager = NotificationManagerCompat.from(this@LanForegroundService)
                    manager.notify(
                        SERVICE_NOTIFICATION_ID,
                        buildOngoingNotification(onlineCount, localIp)
                    )
                }
            }
        }
    }

    private fun observeIncomingMessagesForAlerts() {
        incomingAlertJob?.cancel()
        incomingAlertJob = serviceScope.launch {
            container.networkService.incomingMessageEvents.collect { message ->
                if (container.activeChatId.value != message.chatId) {
                    postIncomingMessageNotification(message)
                }
            }
        }
    }

    private fun observeCallStateForNotifications() {
        callObserverJob?.cancel()
        callObserverJob = serviceScope.launch {
            container.callManager.callState.collect { callState ->
                when (callState) {
                    is CallUiState.IncomingRinging -> {
                        NotificationManagerCompat.from(this@LanForegroundService).cancel(ONGOING_CALL_NOTIFICATION_ID)
                        postIncomingCallNotification(callState)
                    }

                    is CallUiState.OutgoingRinging -> {
                        NotificationManagerCompat.from(this@LanForegroundService).cancel(INCOMING_CALL_NOTIFICATION_ID)
                        postOngoingCallNotification(
                            peerName = callState.peerName,
                            statusLabel = getString(R.string.outgoing_ringing)
                        )
                    }

                    is CallUiState.ActiveCall -> {
                        NotificationManagerCompat.from(this@LanForegroundService).cancel(INCOMING_CALL_NOTIFICATION_ID)
                        postOngoingCallNotification(
                            peerName = callState.peerName,
                            statusLabel = if (callState.callType == LanProtocol.CALL_TYPE_VIDEO) {
                                getString(R.string.video_call_action)
                            } else {
                                getString(R.string.voice_call_action)
                            }
                        )
                    }

                    CallUiState.Idle -> {
                        cancelCallNotifications()
                    }
                }
            }
        }
    }

    private fun postIncomingCallNotification(incoming: CallUiState.IncomingRinging) {
        if (!canPostNotifications()) return

        val openCallIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_NEW_TASK
            putExtra(EXTRA_CALL_ACTION, ACTION_OPEN_CALL)
        }
        val contentPendingIntent = PendingIntent.getActivity(
            this,
            301,
            openCallIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val answerIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_NEW_TASK
            putExtra(EXTRA_CALL_ACTION, ACTION_ANSWER_CALL)
        }
        val answerPendingIntent = PendingIntent.getActivity(
            this,
            302,
            answerIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val declineIntent = Intent(this, LanForegroundService::class.java).apply {
            action = ACTION_DECLINE_CALL
        }
        val declinePendingIntent = PendingIntent.getService(
            this,
            303,
            declineIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val isLocked = container.authLockManager.isLocked()
        val displayName = if (isLocked) getString(R.string.app_name) else incoming.peerName
        val caller = Person.Builder()
            .setName(displayName)
            .setImportant(true)
            .build()

        val callSubtitle = if (isLocked) {
            "مكالمة واردة — افتح التطبيق للرد"
        } else if (incoming.callType == LanProtocol.CALL_TYPE_VIDEO) {
            getString(R.string.incoming_video_call)
        } else {
            getString(R.string.incoming_voice_call)
        }

        val customCallToneEnabled = container.identityPreferences.settings.value.customCallToneEnabled

        val builder = NotificationCompat.Builder(this, CHANNEL_CALLS_ID)
            .setSmallIcon(android.R.drawable.stat_sys_phone_call)
            .setContentTitle(displayName)
            .setContentText(callSubtitle)
            .setCategory(NotificationCompat.CATEGORY_CALL)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setSilent(customCallToneEnabled)
            .setOngoing(true)
            .setAutoCancel(false)
            .setContentIntent(contentPendingIntent)

        if (!isLocked) {
            builder.setStyle(
                NotificationCompat.CallStyle.forIncomingCall(
                    caller,
                    declinePendingIntent,
                    answerPendingIntent
                ).setIsVideo(incoming.callType == LanProtocol.CALL_TYPE_VIDEO)
            )
            builder.addPerson(caller)
        }

        NotificationManagerCompat.from(this).notify(INCOMING_CALL_NOTIFICATION_ID, builder.build())
    }

    private fun postOngoingCallNotification(peerName: String, statusLabel: String) {
        if (!canPostNotifications()) return

        val openCallIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_NEW_TASK
            putExtra(EXTRA_CALL_ACTION, ACTION_OPEN_CALL)
        }
        val contentPendingIntent = PendingIntent.getActivity(
            this,
            304,
            openCallIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val hangupIntent = Intent(this, LanForegroundService::class.java).apply {
            action = ACTION_HANGUP_CALL
        }
        val hangupPendingIntent = PendingIntent.getService(
            this,
            305,
            hangupIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val peerPerson = Person.Builder()
            .setName(peerName)
            .setImportant(true)
            .build()

        val notification = NotificationCompat.Builder(this, CHANNEL_CALLS_ID)
            .setSmallIcon(android.R.drawable.stat_sys_phone_call)
            .setContentTitle(peerName)
            .setContentText(statusLabel)
            .setCategory(NotificationCompat.CATEGORY_CALL)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(contentPendingIntent)
            .setStyle(
                NotificationCompat.CallStyle.forOngoingCall(
                    peerPerson,
                    hangupPendingIntent
                )
            )
            .addPerson(peerPerson)
            .build()

        NotificationManagerCompat.from(this).notify(ONGOING_CALL_NOTIFICATION_ID, notification)
    }

    private fun cancelCallNotifications() {
        NotificationManagerCompat.from(this).apply {
            cancel(INCOMING_CALL_NOTIFICATION_ID)
            cancel(ONGOING_CALL_NOTIFICATION_ID)
        }
    }

    private fun buildOngoingNotification(onlineCount: Int, localIp: String): Notification {
        val openAppIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openPendingIntent = PendingIntent.getActivity(
            this,
            0,
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val stopIntent = Intent(this, LanForegroundService::class.java).apply {
            action = ACTION_STOP_SERVICE
        }
        val stopPendingIntent = PendingIntent.getService(
            this,
            1,
            stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val statusText = if (onlineCount > 0) {
            "$onlineCount أجهزة متصلة"
        } else {
            "بانتظار الأجهزة على الشبكة المتاحة"
        }

        return NotificationCompat.Builder(this, CHANNEL_SERVICE_ID)
            .setSmallIcon(android.R.drawable.stat_notify_chat)
            .setContentTitle(getString(R.string.app_name))
            .setContentText(statusText)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setContentIntent(openPendingIntent)
            .addAction(0, getString(R.string.stop_service_action), stopPendingIntent)
            .build()
    }

    private suspend fun postIncomingMessageNotification(message: MessageEntity) {
        if (!canPostNotifications()) return

        val isLocked = container.authLockManager.isLocked()
        val hidePreviews = isLocked || container.identityPreferences.settings.value.hideNotificationPreviews
        val openChatIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_CHAT_ID, message.chatId)
        }
        val pendingIntent = PendingIntent.getActivity(
            this,
            message.chatId.hashCode(),
            openChatIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val title = if (isLocked) {
            getString(R.string.app_name)
        } else {
            when (message.chatType) {
                LanProtocol.CHAT_TYPE_GROUP -> "${getString(R.string.group_lan_title)} • ${message.senderName}"
                LanProtocol.CHAT_TYPE_GROUP_CUSTOM -> {
                    val groupName = container.database.groupDao().getGroupById(message.chatId)?.name
                        ?: "مجموعة محلية"
                    "$groupName • ${message.senderName}"
                }
                else -> message.senderName
            }
        }

        val bodyText = if (hidePreviews) {
            getString(R.string.locked_notification_body)
        } else {
            when (message.type) {
                LanProtocol.MSG_TYPE_IMAGE -> "أرسل صورة: ${message.fileName ?: "صورة"}"
                LanProtocol.MSG_TYPE_FILE -> "أرسل ملفاً: ${message.fileName ?: "ملف"}"
                LanProtocol.MSG_TYPE_VOICE -> "رسالة صوتية (${message.content})"
                LanProtocol.MSG_TYPE_CALL -> message.content
                else -> message.content
            }
        }

        val settings = container.identityPreferences.settings.value
        val useCustomMessageTone = settings.customMessageToneEnabled

        val notification = NotificationCompat.Builder(this, CHANNEL_MESSAGES_ID)
            .setSmallIcon(android.R.drawable.stat_notify_chat)
            .setContentTitle(title)
            .setContentText(bodyText)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setSilent(useCustomMessageTone)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setContentIntent(pendingIntent)
            .build()

        NotificationManagerCompat.from(this).notify(
            if (isLocked) LOCKED_MESSAGE_NOTIFICATION_ID else message.chatId.hashCode() + 2000,
            notification
        )

        if (useCustomMessageTone) {
            container.ringtoneEngine.playIncomingMessageTone(
                CustomToneConfig(
                    isCallTone = false,
                    enabled = true,
                    sourceMode = settings.customMessageToneSourceMode,
                    presetKey = settings.customMessageTonePreset,
                    pitchHz = settings.customMessageTonePitchHz,
                    tempoBpm = settings.customMessageToneTempoBpm,
                    repeatCount = settings.customMessageToneRepeat,
                    customName = settings.customMessageToneName,
                    wavPath = settings.customMessageTonePath,
                    importedPath = settings.customMessageToneImportedPath,
                    importedName = settings.customMessageToneImportedName
                )
            )
        }
    }

    private fun canPostNotifications(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    private fun createNotificationChannels() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = getSystemService(NotificationManager::class.java) ?: return
            val serviceChannel = NotificationChannel(
                CHANNEL_SERVICE_ID,
                getString(R.string.notif_channel_service_name),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = getString(R.string.notif_channel_service_desc)
            }
            val messagesChannel = NotificationChannel(
                CHANNEL_MESSAGES_ID,
                getString(R.string.notif_channel_messages_name),
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = getString(R.string.notif_channel_messages_desc)
            }
            val callsChannel = NotificationChannel(
                CHANNEL_CALLS_ID,
                getString(R.string.notif_channel_calls_name),
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = getString(R.string.notif_channel_calls_desc)
                enableVibration(true)
            }
            val securityChannel = NotificationChannel(
                CHANNEL_SECURITY_ID,
                getString(R.string.notif_channel_security_name),
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = getString(R.string.notif_channel_security_desc)
            }
            manager.createNotificationChannel(serviceChannel)
            manager.createNotificationChannel(messagesChannel)
            manager.createNotificationChannel(callsChannel)
            manager.createNotificationChannel(securityChannel)
        }
    }

    override fun onDestroy() {
        statusObserverJob?.cancel()
        incomingAlertJob?.cancel()
        callObserverJob?.cancel()
        securityAlertJob?.cancel()
        serviceScope.cancel()
        container.callManager.endCurrentCall()
        container.networkService.stop()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        const val CHANNEL_SERVICE_ID = "lan_service_channel"
        const val CHANNEL_MESSAGES_ID = "lan_messages_channel"
        const val CHANNEL_CALLS_ID = "lan_calls_channel"
        const val CHANNEL_SECURITY_ID = "lan_security_channel"
        const val SERVICE_NOTIFICATION_ID = 1001
        const val INCOMING_CALL_NOTIFICATION_ID = 1002
        const val ONGOING_CALL_NOTIFICATION_ID = 1003
        const val LOCKED_MESSAGE_NOTIFICATION_ID = 1999
        const val SECURITY_ALERT_NOTIFICATION_ID_BASE = 4000
        const val ACTION_STOP_SERVICE = "com.example.action.STOP_LAN_SERVICE"
        const val ACTION_OPEN_CALL = "com.example.action.OPEN_CALL"
        const val ACTION_ANSWER_CALL = "com.example.action.ANSWER_CALL"
        const val ACTION_DECLINE_CALL = "com.example.action.DECLINE_CALL"
        const val ACTION_HANGUP_CALL = "com.example.action.HANGUP_CALL"
        const val EXTRA_CHAT_ID = "extra_chat_id"
        const val EXTRA_CALL_ACTION = "extra_call_action"

        fun start(context: Context) {
            val intent = Intent(context, LanForegroundService::class.java)
            ContextCompat.startForegroundService(context, intent)
        }

        fun stop(context: Context) {
            val intent = Intent(context, LanForegroundService::class.java)
            context.stopService(intent)
        }
    }
}
