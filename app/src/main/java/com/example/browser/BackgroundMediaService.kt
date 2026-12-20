package com.example.browser

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.graphics.BitmapFactory
import android.graphics.drawable.Icon
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaMetadata
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.net.wifi.WifiManager
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R

class BackgroundMediaService : Service() {

    private var wakeLock: PowerManager.WakeLock? = null
    private var wifiLock: WifiManager.WifiLock? = null
    private var mediaSession: MediaSession? = null
    private var audioManager: AudioManager? = null
    private var audioFocusRequest: AudioFocusRequest? = null
    private var hasAudioFocus: Boolean = false
    private var resumeOnAudioFocusGain: Boolean = false
    private var noisyReceiverRegistered: Boolean = false

    private var currentTitle: String = "Background media playing"
    private var currentHost: String = "AA browse"
    private var currentIsPlaying: Boolean = true

    private val audioFocusListener = AudioManager.OnAudioFocusChangeListener { focusChange ->
        when (focusChange) {
            AudioManager.AUDIOFOCUS_LOSS -> {
                resumeOnAudioFocusGain = false
                hasAudioFocus = false
                if (currentIsPlaying) {
                    currentIsPlaying = false
                    sendMediaCommand(CMD_PAUSE)
                    refreshSessionAndNotification()
                }
            }
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> {
                if (currentIsPlaying) {
                    resumeOnAudioFocusGain = true
                    currentIsPlaying = false
                    sendMediaCommand(CMD_PAUSE)
                    refreshSessionAndNotification()
                }
            }
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> {
                if (currentIsPlaying) {
                    sendMediaCommand(CMD_DUCK_START)
                }
            }
            AudioManager.AUDIOFOCUS_GAIN -> {
                hasAudioFocus = true
                sendMediaCommand(CMD_DUCK_END)
                if (resumeOnAudioFocusGain) {
                    resumeOnAudioFocusGain = false
                    currentIsPlaying = true
                    sendMediaCommand(CMD_PLAY)
                    refreshSessionAndNotification()
                }
            }
        }
    }

    private val becomingNoisyReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == AudioManager.ACTION_AUDIO_BECOMING_NOISY && currentIsPlaying) {
                resumeOnAudioFocusGain = false
                currentIsPlaying = false
                sendMediaCommand(CMD_PAUSE)
                refreshSessionAndNotification()
            }
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        ensureChannel()
        audioManager = getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        initMediaSession()
        runCatching {
            ContextCompat.registerReceiver(
                this,
                becomingNoisyReceiver,
                IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY),
                ContextCompat.RECEIVER_EXPORTED
            )
            noisyReceiverRegistered = true
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                handleStopAll()
                return START_NOT_STICKY
            }
            ACTION_PLAY_PAUSE -> {
                if (currentIsPlaying) {
                    resumeOnAudioFocusGain = false
                    currentIsPlaying = false
                    sendMediaCommand(CMD_PAUSE)
                } else {
                    resumeOnAudioFocusGain = false
                    requestAudioFocusIfNeeded()
                    currentIsPlaying = true
                    sendMediaCommand(CMD_PLAY)
                }
                refreshSessionAndNotification()
            }
            ACTION_REWIND -> {
                sendMediaCommand(CMD_REWIND)
                refreshSessionAndNotification()
            }
            ACTION_FORWARD -> {
                sendMediaCommand(CMD_FORWARD)
                refreshSessionAndNotification()
            }
            else -> {
                val titleExtra = intent?.getStringExtra(EXTRA_TITLE)?.trim()
                val hostExtra = intent?.getStringExtra(EXTRA_HOST)?.trim()
                if (!titleExtra.isNullOrBlank()) currentTitle = titleExtra
                if (!hostExtra.isNullOrBlank()) currentHost = hostExtra
                if (intent?.hasExtra(EXTRA_IS_PLAYING) == true) {
                    currentIsPlaying = intent.getBooleanExtra(EXTRA_IS_PLAYING, true)
                }
                if (currentIsPlaying) {
                    requestAudioFocusIfNeeded()
                    acquireWakeLocks()
                } else {
                    releaseWakeLocks()
                }
                refreshSessionAndNotification()
            }
        }
        return START_STICKY
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        abandonAudioFocus()
        releaseWakeLocks()
        stopForegroundCompat()
        stopSelf()
        super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        if (noisyReceiverRegistered) {
            runCatching { unregisterReceiver(becomingNoisyReceiver) }
            noisyReceiverRegistered = false
        }
        abandonAudioFocus()
        releaseWakeLocks()
        runCatching {
            mediaSession?.isActive = false
            mediaSession?.release()
        }
        mediaSession = null
        super.onDestroy()
    }

    private fun initMediaSession() {
        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openPending = PendingIntent.getActivity(
            this,
            100,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        mediaSession = MediaSession(this, "AABrowseMediaSession").apply {
            setSessionActivity(openPending)
            setCallback(object : MediaSession.Callback() {
                override fun onPlay() {
                    resumeOnAudioFocusGain = false
                    requestAudioFocusIfNeeded()
                    currentIsPlaying = true
                    sendMediaCommand(CMD_PLAY)
                    acquireWakeLocks()
                    refreshSessionAndNotification()
                }

                override fun onPause() {
                    resumeOnAudioFocusGain = false
                    currentIsPlaying = false
                    sendMediaCommand(CMD_PAUSE)
                    releaseWakeLocks()
                    refreshSessionAndNotification()
                }

                override fun onFastForward() {
                    sendMediaCommand(CMD_FORWARD)
                }

                override fun onRewind() {
                    sendMediaCommand(CMD_REWIND)
                }

                override fun onSkipToNext() {
                    sendMediaCommand(CMD_FORWARD)
                }

                override fun onSkipToPrevious() {
                    sendMediaCommand(CMD_REWIND)
                }

                override fun onStop() {
                    handleStopAll()
                }
            })
            isActive = true
        }
    }

    private fun handleStopAll() {
        resumeOnAudioFocusGain = false
        currentIsPlaying = false
        sendBroadcast(Intent(ACTION_BG_PLAY_STOPPED).setPackage(packageName))
        abandonAudioFocus()
        releaseWakeLocks()
        runCatching {
            mediaSession?.setPlaybackState(
                PlaybackState.Builder()
                    .setState(PlaybackState.STATE_STOPPED, PlaybackState.PLAYBACK_POSITION_UNKNOWN, 0f)
                    .build()
            )
            mediaSession?.isActive = false
        }
        stopForegroundCompat()
        stopSelf()
    }

    private fun sendMediaCommand(command: String) {
        val intent = Intent(ACTION_BG_MEDIA_COMMAND).apply {
            setPackage(packageName)
            putExtra(EXTRA_COMMAND, command)
        }
        sendBroadcast(intent)
    }

    private fun refreshSessionAndNotification() {
        updateMediaSessionState()
        val notification = buildNotification(
            title = currentTitle,
            host = currentHost,
            isPlaying = currentIsPlaying
        )
        startForegroundCompat(notification)
    }

    private fun updateMediaSessionState() {
        val session = mediaSession ?: return
        val actions = PlaybackState.ACTION_PLAY or
            PlaybackState.ACTION_PAUSE or
            PlaybackState.ACTION_PLAY_PAUSE or
            PlaybackState.ACTION_STOP or
            PlaybackState.ACTION_REWIND or
            PlaybackState.ACTION_FAST_FORWARD or
            PlaybackState.ACTION_SKIP_TO_PREVIOUS or
            PlaybackState.ACTION_SKIP_TO_NEXT

        val stateCode = if (currentIsPlaying) {
            PlaybackState.STATE_PLAYING
        } else {
            PlaybackState.STATE_PAUSED
        }

        session.setPlaybackState(
            PlaybackState.Builder()
                .setActions(actions)
                .setState(
                    stateCode,
                    PlaybackState.PLAYBACK_POSITION_UNKNOWN,
                    if (currentIsPlaying) 1.0f else 0f
                )
                .build()
        )
        session.setMetadata(
            MediaMetadata.Builder()
                .putString(MediaMetadata.METADATA_KEY_TITLE, currentTitle)
                .putString(MediaMetadata.METADATA_KEY_ARTIST, currentHost)
                .putString(MediaMetadata.METADATA_KEY_ALBUM, "AA browse")
                .putLong(MediaMetadata.METADATA_KEY_DURATION, -1L)
                .build()
        )
        session.isActive = true
    }

    private fun requestAudioFocusIfNeeded() {
        if (hasAudioFocus) return
        val am = audioManager ?: return
        val result = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val req = audioFocusRequest ?: AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .build()
                )
                .setAcceptsDelayedFocusGain(true)
                .setWillPauseWhenDucked(false)
                .setOnAudioFocusChangeListener(audioFocusListener)
                .build().also { audioFocusRequest = it }
            am.requestAudioFocus(req)
        } else {
            @Suppress("DEPRECATION")
            am.requestAudioFocus(
                audioFocusListener,
                AudioManager.STREAM_MUSIC,
                AudioManager.AUDIOFOCUS_GAIN
            )
        }
        hasAudioFocus = (result == AudioManager.AUDIOFOCUS_REQUEST_GRANTED)
    }

    private fun abandonAudioFocus() {
        val am = audioManager ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            audioFocusRequest?.let { req ->
                runCatching { am.abandonAudioFocusRequest(req) }
            }
        } else {
            @Suppress("DEPRECATION")
            runCatching { am.abandonAudioFocus(audioFocusListener) }
        }
        hasAudioFocus = false
    }

    private fun startForegroundCompat(notification: Notification) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun stopForegroundCompat() {
        stopForeground(STOP_FOREGROUND_REMOVE)
    }

    private fun ensureChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            if (nm.getNotificationChannel(CHANNEL_ID) == null) {
                val channel = NotificationChannel(
                    CHANNEL_ID,
                    "Background Media Player",
                    NotificationManager.IMPORTANCE_LOW
                ).apply {
                    description = "System audio & lock-screen controls for AA browse background playback"
                    setShowBadge(false)
                    lockscreenVisibility = Notification.VISIBILITY_PUBLIC
                }
                nm.createNotificationChannel(channel)
            }
        }
    }

    private fun buildNotification(title: String, host: String, isPlaying: Boolean): Notification {
        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openPending = PendingIntent.getActivity(
            this,
            100,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val rewindPending = PendingIntent.getService(
            this,
            102,
            Intent(this, BackgroundMediaService::class.java).apply { action = ACTION_REWIND },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val playPausePending = PendingIntent.getService(
            this,
            103,
            Intent(this, BackgroundMediaService::class.java).apply { action = ACTION_PLAY_PAUSE },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val forwardPending = PendingIntent.getService(
            this,
            104,
            Intent(this, BackgroundMediaService::class.java).apply { action = ACTION_FORWARD },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val stopPending = PendingIntent.getService(
            this,
            101,
            Intent(this, BackgroundMediaService::class.java).apply { action = ACTION_STOP },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val rewindAction = Notification.Action.Builder(
            Icon.createWithResource(this, R.drawable.ic_bg_media_rewind),
            "Rewind 10s",
            rewindPending
        ).build()

        val playPauseAction = Notification.Action.Builder(
            Icon.createWithResource(
                this,
                if (isPlaying) R.drawable.ic_bg_media_pause else R.drawable.ic_bg_media_play
            ),
            if (isPlaying) "Pause" else "Play",
            playPausePending
        ).build()

        val forwardAction = Notification.Action.Builder(
            Icon.createWithResource(this, R.drawable.ic_bg_media_forward),
            "Forward 10s",
            forwardPending
        ).build()

        val stopAction = Notification.Action.Builder(
            Icon.createWithResource(this, R.drawable.ic_bg_media_stop),
            "Stop",
            stopPending
        ).build()

        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, CHANNEL_ID)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
        }

        val statusSuffix = if (isPlaying) "Playing in background" else "Paused"
        builder.setSmallIcon(R.drawable.ic_bg_play_notification)
            .setContentTitle(title)
            .setContentText("$host • $statusSuffix")
            .setSubText("AA browse")
            .setContentIntent(openPending)
            .setOngoing(isPlaying)
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setCategory(Notification.CATEGORY_TRANSPORT)
            .addAction(rewindAction)
            .addAction(playPauseAction)
            .addAction(forwardAction)
            .addAction(stopAction)

        runCatching {
            val largeBitmap = BitmapFactory.decodeResource(resources, R.mipmap.ic_launcher)
            if (largeBitmap != null) {
                builder.setLargeIcon(largeBitmap)
            }
        }

        mediaSession?.let { session ->
            builder.style = Notification.MediaStyle()
                .setMediaSession(session.sessionToken)
                .setShowActionsInCompactView(0, 1, 2)
        }

        return builder.build()
    }

    private fun acquireWakeLocks() {
        runCatching {
            if (wakeLock == null) {
                val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
                wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "AABrowse:BgMediaWakeLock").apply {
                    setReferenceCounted(false)
                }
            }
            if (wakeLock?.isHeld == false) {
                wakeLock?.acquire(4 * 60 * 60 * 1000L)
            }
        }
        runCatching {
            if (wifiLock == null) {
                val wm = applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
                val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    WifiManager.WIFI_MODE_FULL_LOW_LATENCY
                } else {
                    @Suppress("DEPRECATION")
                    WifiManager.WIFI_MODE_FULL_HIGH_PERF
                }
                wifiLock = wm?.createWifiLock(mode, "AABrowse:BgMediaWifiLock")?.apply {
                    setReferenceCounted(false)
                }
            }
            if (wifiLock?.isHeld == false) {
                wifiLock?.acquire()
            }
        }
    }

    private fun releaseWakeLocks() {
        runCatching {
            if (wakeLock?.isHeld == true) {
                wakeLock?.release()
            }
        }
        wakeLock = null
        runCatching {
            if (wifiLock?.isHeld == true) {
                wifiLock?.release()
            }
        }
        wifiLock = null
    }

    companion object {
        const val CHANNEL_ID = "aa_bg_media_channel"
        const val NOTIFICATION_ID = 4102
        const val ACTION_START_OR_UPDATE = "com.example.browser.ACTION_BG_PLAY_START"
        const val ACTION_PLAY_PAUSE = "com.example.browser.ACTION_BG_PLAY_PAUSE"
        const val ACTION_REWIND = "com.example.browser.ACTION_BG_PLAY_REWIND"
        const val ACTION_FORWARD = "com.example.browser.ACTION_BG_PLAY_FORWARD"
        const val ACTION_STOP = "com.example.browser.ACTION_BG_PLAY_STOP"
        const val ACTION_BG_PLAY_STOPPED = "com.example.browser.ACTION_BG_PLAY_STOPPED"
        const val ACTION_BG_MEDIA_COMMAND = "com.example.browser.ACTION_BG_MEDIA_COMMAND"
        const val EXTRA_TITLE = "extra_title"
        const val EXTRA_HOST = "extra_host"
        const val EXTRA_IS_PLAYING = "extra_is_playing"
        const val EXTRA_COMMAND = "extra_command"

        const val CMD_PLAY = "play"
        const val CMD_PAUSE = "pause"
        const val CMD_TOGGLE = "toggle"
        const val CMD_REWIND = "rewind"
        const val CMD_FORWARD = "forward"
        const val CMD_DUCK_START = "duck_start"
        const val CMD_DUCK_END = "duck_end"

        fun startOrUpdate(
            context: Context,
            title: String,
            host: String,
            isPlaying: Boolean = true
        ) {
            val intent = Intent(context, BackgroundMediaService::class.java).apply {
                action = ACTION_START_OR_UPDATE
                putExtra(EXTRA_TITLE, title)
                putExtra(EXTRA_HOST, host)
                putExtra(EXTRA_IS_PLAYING, isPlaying)
            }
            runCatching {
                ContextCompat.startForegroundService(context, intent)
            }
        }

        fun stop(context: Context) {
            runCatching {
                context.stopService(Intent(context, BackgroundMediaService::class.java))
            }
        }
    }
}
