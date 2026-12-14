package com.mewname.app

import android.app.*
import android.content.*
import android.content.pm.ServiceInfo
import android.graphics.*
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.provider.Settings
import android.util.Log
import android.view.*
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import android.widget.ArrayAdapter
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.mewname.app.domain.AppLanguage
import com.mewname.app.domain.BackgroundReferenceMatcher
import com.mewname.app.domain.BattleAdvice
import com.mewname.app.domain.BattleAdvisor
import com.mewname.app.domain.BattleMode
import com.mewname.app.domain.GameTextRepository
import com.mewname.app.domain.NameGenerator
import com.mewname.app.domain.OcrPokemonParser
import com.mewname.app.domain.PokemonReadSessionMerger
import com.mewname.app.domain.UniquePokemonCatalog
import com.mewname.app.domain.ReviewPolicy
import com.mewname.app.model.EvolutionFlag
import com.mewname.app.model.EvolutionIconDebugInfo
import com.mewname.app.model.Gender
import com.mewname.app.model.IvDebugInfo
import com.mewname.app.model.LevelDebugInfo
import com.mewname.app.model.NamingConfig
import com.mewname.app.model.NamingField
import com.mewname.app.model.NormalizedDebugRect
import com.mewname.app.model.PokemonScreenData
import com.mewname.app.model.PokemonSize
import com.mewname.app.model.PvpLeague
import com.mewname.app.model.AdventureEffectDebugInfo
import com.mewname.app.model.BackgroundDebugInfo
import com.mewname.app.model.LegacyDebugInfo
import com.mewname.app.model.VivillonPattern
import com.mewname.app.model.effectiveBlocks
import com.mewname.app.model.defaultNamingConfigs
import com.mewname.app.model.ensureBuiltInNamingConfigs
import com.mewname.app.ocr.OcrEngine
import com.mewname.app.ocr.OcrResult
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import kotlin.math.abs

class OverlayService : Service(), LifecycleOwner, SavedStateRegistryOwner, ViewModelStoreOwner {
    companion object {
        private val bubbleActive = kotlinx.coroutines.flow.MutableStateFlow(false)
        val isBubbleActive: kotlinx.coroutines.flow.StateFlow<Boolean> = bubbleActive
        private const val TAG = "OverlayService"
        private const val CAPTURE_AFTER_HIDE_DELAY_MS = 260L
        private const val CAPTURE_HIDE_SETTLE_FRAMES = 3
        private const val CAPTURE_CLOSING_WINDOW_EXTRA_MS = 100L
        private const val CAPTURE_RECENT_CLOSE_MS = 600L
        private const val OVERLAY_PERMISSION_CHECK_INTERVAL_MS = 2_500L
        const val ACTION_CAPTURE_PERMISSION_INVALID = "com.mewname.app.action.CAPTURE_PERMISSION_INVALID"
        const val ACTION_OVERLAY_PERMISSION_INVALID = "com.mewname.app.action.OVERLAY_PERMISSION_INVALID"
    }
    private data class BubbleLogSnapshot(
        val capturedAtMillis: Long,
        val bitmapWidth: Int,
        val bitmapHeight: Int,
        val rawText: String,
        val ocrLineLogs: List<String>,
        val parsedData: PokemonScreenData,
        val capturedData: PokemonScreenData = parsedData,
        val reviewableFields: List<NamingField>,
        val generatedResults: List<Pair<String, String>>,
        val reviewedData: PokemonScreenData? = null,
        val analysisTimings: List<String> = emptyList()
    )

    private data class BattleLogSnapshot(
        val capturedAtMillis: Long,
        val bitmapWidth: Int,
        val bitmapHeight: Int,
        val stage: String,
        val rawText: String,
        val ocrLineLogs: List<String>,
        val advice: BattleAdvice
    )

    // Kept only while log options are on, for "Registrar nota"; the bitmap is the full captured screen.
    private class NoteCapture(val capturedAtMillis: Long, val bitmap: Bitmap, val rawText: String, val ocrLineLogs: List<String>)

    private lateinit var windowManager: WindowManager
    private val overlaySizePrefs by lazy { getSharedPreferences("home_layout", Context.MODE_PRIVATE) }
    private val overlaySizeListener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (key == OverlaySizeSettings.BUBBLE) {
            hideBubbleActions()
            floatingButton?.let { button ->
                applyBubbleSize(button)
                button.post {
                    if (button === floatingButton) {
                        (button.layoutParams as? WindowManager.LayoutParams)?.let { params ->
                            val metrics = resources.displayMetrics
                            params.x = params.x.coerceIn(0, (metrics.widthPixels - button.width).coerceAtLeast(0))
                            params.y = params.y.coerceIn(0, (metrics.heightPixels - button.height).coerceAtLeast(0))
                            updateOverlayViewLayout(button, params)
                        }
                    }
                }
            }
        }
    }
    private fun applyBubbleSize(button: View) {
        val scale = OverlaySizeSettings.scale(overlaySizePrefs, OverlaySizeSettings.BUBBLE)
        val padding = (resources.getDimensionPixelSize(R.dimen.overlay_bubble_padding) * scale).toInt()
        val size = (resources.getDimensionPixelSize(R.dimen.overlay_bubble_icon_size) * scale).toInt()
        button.setPadding(padding, padding, padding, padding)
        button.findViewById<ImageView>(R.id.floating_icon)?.let { icon ->
            icon.layoutParams = icon.layoutParams.apply { width = size; height = size }
        }
    }
    private var floatingButton: View? = null
    private var bubbleMenuView: View? = null
    private var profileFeedbackView: View? = null
    private var resultsView: View? = null
    private var lastOverlayDetachedAt = 0L
    private var isCaptureInProgress = false
    private var closingForPermissionLoss = false
    private var loadingView: View? = null
    private var dismissTargetView: View? = null
    private var bubbleDismissMode = false
    private var loadingTitleView: TextView? = null
    private var loadingDetailView: TextView? = null
    private val serviceJob = kotlinx.coroutines.SupervisorJob()
    private val serviceScope = CoroutineScope(Dispatchers.Main + serviceJob)
    private val attachedOverlays = mutableSetOf<View>()
    private val overlayWindows by lazy {
        OverlayWindowHost(this, { windowManager }, attachedOverlays, { closingForPermissionLoss }) { reason ->
            closeBubbleForPermissionLoss(overlayPermissionLost = true, reason = reason)
        }
    }
    private val dailyMissions by lazy { DailyMissionOverlay(this, ::addOverlayView, ::detachOverlay, ::updateOverlayViewLayout) {
        floatingButton?.let { button ->
            (button.layoutParams as? WindowManager.LayoutParams)?.let { updateOverlayViewLayout(button, it) }
        }
    } }
    private val captureSession by lazy {
        OverlayCaptureSession(this) { reason ->
            closeBubbleForPermissionLoss(overlayPermissionLost = false, reason = reason)
        }
    }
    private val captureProcessingTask = CurrentReadTask()
    private val mainHandler = Handler(Looper.getMainLooper())
    private val overlayPermissionWatchdog = object : Runnable {
        override fun run() {
            if (!Settings.canDrawOverlays(this@OverlayService)) {
                closeBubbleForPermissionLoss(overlayPermissionLost = true, reason = "Permissao de sobreposicao revogada")
                return
            }
            mainHandler.postDelayed(this, OVERLAY_PERMISSION_CHECK_INTERVAL_MS)
        }
    }

    private val lifecycleRegistry = LifecycleRegistry(this)
    private val savedStateController = SavedStateRegistryController.create(this)
    private val overlayViewModelStore = ViewModelStore()
    
    private val parser = OcrPokemonParser()
    private val generator = NameGenerator()
    private val ocrEngine = OcrEngine()
    private val sessionMerger = PokemonReadSessionMerger()
    private var lastCapturedData: PokemonScreenData? = null
    private var lastBubbleLogSnapshot: BubbleLogSnapshot? = null
    private var lastBattleLogSnapshot: BattleLogSnapshot? = null
    private var lastNoteCapture: NoteCapture? = null
    private val bubbleLongPressTimeoutMillis = 450L

    override fun onBind(intent: Intent?): IBinder? = null

    override val lifecycle: Lifecycle
        get() = lifecycleRegistry

    override val savedStateRegistry: SavedStateRegistry
        get() = savedStateController.savedStateRegistry

    override val viewModelStore: ViewModelStore
        get() = overlayViewModelStore

    override fun onCreate() {
        super.onCreate()
        savedStateController.performAttach()
        savedStateController.performRestore(Bundle())
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_CREATE)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_START)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        startForegroundService()
        if (!Settings.canDrawOverlays(this)) {
            closeBubbleForPermissionLoss(
                overlayPermissionLost = true,
                reason = "Permissao de sobreposicao indisponivel ao iniciar"
            )
            return
        }
        overlaySizePrefs.registerOnSharedPreferenceChangeListener(overlaySizeListener)
        showFloatingButton()
        if (!closingForPermissionLoss) dailyMissions.start()
        bubbleActive.value = !closingForPermissionLoss && floatingButton in attachedOverlays
        if (!closingForPermissionLoss) mainHandler.post(overlayPermissionWatchdog)
        // The first read used to pay for the OCR model, the Rocket quote tables and the background
        // references (several seconds in total); prepare them while the user switches to the game.
        serviceScope.launch(Dispatchers.IO) {
            AppLanguage.entries.forEach { GameTextRepository.rocketQuotes(applicationContext, it) }
        }
        serviceScope.launch(Dispatchers.Default) {
            runCatching { BackgroundReferenceMatcher().warmUp(applicationContext) }
        }
        serviceScope.launch(Dispatchers.Default) {
            val blank = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888)
            try {
                runCatching { ocrEngine.extractText(blank) }
            } finally {
                blank.recycle()
            }
        }
    }
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (closingForPermissionLoss) return START_NOT_STICKY
        if (intent?.action == "STOP_SERVICE") {
            stopOverlayService()
            return START_NOT_STICKY
        }
        
        val newProjectionData = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent?.getParcelableExtra("PROJECTION_DATA", Intent::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent?.getParcelableExtra("PROJECTION_DATA")
        }
        if (newProjectionData != null) {
            captureSession.initialize(newProjectionData)
            // A failed start already closed the service with an error; opening the game would hide it.
            if (!closingForPermissionLoss && captureSession.imageReader != null) launchPokemonGo()
        }
        
        return START_NOT_STICKY
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        stopOverlayService()
        super.onTaskRemoved(rootIntent)
    }

    private fun startForegroundService() {
        val channelId = "overlay_service_channel"
        val channel = NotificationChannel(channelId, "MewName Overlay", NotificationManager.IMPORTANCE_LOW)
        getSystemService(NotificationManager::class.java).createNotificationChannel(channel)

        val notification = NotificationCompat.Builder(this, channelId)
            .setContentTitle("MewName Modo Jogo")
            .setContentText("Bolinha ativa. Clique para capturar.")
            .setSmallIcon(android.R.drawable.ic_menu_camera)
            .setOngoing(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .build()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(1, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION)
        } else {
            startForeground(1, notification)
        }
    }

    private fun addOverlayView(view: View, params: WindowManager.LayoutParams): Boolean =
        overlayWindows.addOverlayView(view, params)

    private fun updateOverlayViewLayout(view: View?, params: WindowManager.LayoutParams): Boolean {
        if (view != null && view === floatingButton) dailyMissions.followBubble(view, params)
        return overlayWindows.updateOverlayViewLayout(view, params)
    }

    private fun closeBubbleForPermissionLoss(overlayPermissionLost: Boolean, reason: String) {
        if (closingForPermissionLoss) return
        Log.w(TAG, reason)
        shutdownOverlays()
        val action = if (overlayPermissionLost) ACTION_OVERLAY_PERMISSION_INVALID else ACTION_CAPTURE_PERMISSION_INVALID
        sendBroadcast(Intent(action).setPackage(packageName))
        stopOverlayService()
    }
    private fun showFloatingButton() {
        floatingButton = LayoutInflater.from(this).inflate(R.layout.layout_floating_button, null)
        floatingButton?.findViewById<ImageView>(R.id.floating_icon)?.apply {
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.rgb(235, 228, 250))
            }
            clipToOutline = true
            setPadding(0, 0, 0, 0)
        }

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            val metrics = resources.displayMetrics
            x = (metrics.widthPixels - 180)
                .coerceAtLeast(0)
            y = (metrics.heightPixels / 2) - 200
        }

        floatingButton?.setOnTouchListener(object : View.OnTouchListener {
            private var initialX = 0
            private var initialY = 0
            private var initialTouchX = 0f
            private var initialTouchY = 0f
            private var longPressTriggered = false
            private val longPressRunnable = Runnable {
                longPressTriggered = true
                showBubbleActions(params)
            }

            override fun onTouch(v: View, event: MotionEvent): Boolean {
                when (event.action) {
                    MotionEvent.ACTION_DOWN -> {
                        initialX = params.x
                        initialY = params.y
                        initialTouchX = event.rawX
                        initialTouchY = event.rawY
                        longPressTriggered = false
                        mainHandler.postDelayed(longPressRunnable, bubbleLongPressTimeoutMillis)
                        return true
                    }
                    MotionEvent.ACTION_MOVE -> {
                        val diffX = abs(event.rawX - initialTouchX)
                        val diffY = abs(event.rawY - initialTouchY)
                        if (!longPressTriggered && (diffX > 20 || diffY > 20)) {
                            mainHandler.removeCallbacks(longPressRunnable)
                        }
                        if (longPressTriggered) return true
                        params.x = initialX + (event.rawX - initialTouchX).toInt()
                        params.y = initialY + (event.rawY - initialTouchY).toInt()
                        updateOverlayViewLayout(floatingButton, params)
                        if (bubbleDismissMode) {
                            updateDismissTargetHighlight(isBubbleOverDismissTarget(params, v))
                        }
                        return true
                    }
                    MotionEvent.ACTION_UP -> {
                        mainHandler.removeCallbacks(longPressRunnable)
                        val diffX = abs(event.rawX - initialTouchX)
                        val diffY = abs(event.rawY - initialTouchY)
                        if (bubbleDismissMode) {
                            val shouldDismiss = isBubbleOverDismissTarget(params, v)
                            hideDismissTarget()
                            bubbleDismissMode = false
                            if (shouldDismiss) {
                                stopOverlayService()
                            }
                        } else if (!longPressTriggered && diffX < 15 && diffY < 15) {
                            captureAndProcess()
                        }
                        return true
                    }
                    MotionEvent.ACTION_CANCEL -> {
                        mainHandler.removeCallbacks(longPressRunnable)
                        if (bubbleDismissMode) {
                            hideDismissTarget()
                            bubbleDismissMode = false
                        }
                        return true
                    }
                }
                return false
            }
        })

        floatingButton?.let { button ->
            applyBubbleSize(button)
            button.addOnLayoutChangeListener { _, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom ->
                if (button === floatingButton &&
                    (right - left != oldRight - oldLeft || bottom - top != oldBottom - oldTop)) {
                    updateOverlayViewLayout(button, params)
                }
            }
            addOverlayView(button, params)
            button.post { if (button === floatingButton) updateOverlayViewLayout(button, params) }
        }
    }

    private fun hideBubbleActions() {
        bubbleMenuView?.let(::detachOverlay)
        bubbleMenuView = null
    }

    private fun showBubbleActions(anchor: WindowManager.LayoutParams) {
        if (closingForPermissionLoss || isCaptureInProgress || resultsView != null) return
        hideBubbleActions()
        val density = resources.displayMetrics.density
        fun dp(value: Int) = (value * density).toInt()
        val language = savedAppLanguage(this)
        val root = android.widget.FrameLayout(this).apply {
            setBackgroundColor(Color.argb(45, 0, 0, 0))
            isFocusableInTouchMode = true
            setOnClickListener { hideBubbleActions() }
            setOnKeyListener { _, key, event ->
                if (key == KeyEvent.KEYCODE_BACK && event.action == KeyEvent.ACTION_UP) {
                    hideBubbleActions()
                    true
                } else false
            }
        }
        val actions = mutableListOf<View>()
        val allSelected = BubbleActionSettings.selectedInOrder(this)
        val selectedActions = allSelected.toSet()
        fun action(key: String, text: String, icon: String, callback: () -> Unit) {
            if (key !in selectedActions) return
            val item = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                setPadding(dp(3), dp(3), dp(3), dp(3))
                contentDescription = text
                tag = key
                isFocusable = true
                tooltipText = text
                setOnClickListener { hideBubbleActions(); callback() }
            }
            item.addView(ImageView(this).apply {
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                scaleType = ImageView.ScaleType.FIT_CENTER
                when (icon) {
                    "capture" -> {
                        setImageResource(R.drawable.mewname_logo)
                        background = GradientDrawable().apply {
                            shape = GradientDrawable.OVAL; setColor(Color.WHITE)
                        }
                        clipToOutline = true
                    }
                    "stop" -> {
                        background = GradientDrawable().apply {
                            shape = GradientDrawable.OVAL; setColor(Color.rgb(113, 102, 200))
                        }
                        setImageDrawable(GradientDrawable().apply {
                            cornerRadius = dp(2).toFloat(); setColor(Color.WHITE)
                        })
                        setPadding(dp(9), dp(9), dp(9), dp(9))
                    }
                    else -> setImageBitmap(AssetBitmapCache.get(this@OverlayService, "menu/glass/$icon.png")?.asAndroidBitmap())
                }
            }, LinearLayout.LayoutParams(dp(32), dp(32)))
            item.addView(TextView(this).apply {
                this.text = text
                textSize = 8f
                gravity = Gravity.CENTER
                setTextColor(Color.WHITE)
                setShadowLayer(dp(2).toFloat(), 0f, 1f, Color.BLACK)
                maxLines = 2
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(20)))
            actions.add(item)
            root.addView(item, android.widget.FrameLayout.LayoutParams(dp(56), dp(56)))
        }
        action("capture", lt(language, "Ler tela", "Read screen", "Leer pantalla"), "capture") { captureAndProcess() }
        action("pokemon", lt(language, "Filtros Pokémon", "Pokémon filters", "Filtros Pokémon"), "filters") {
            showSavedFiltersOverlay(com.mewname.app.domain.FilterScreen.POKEMON)
        }
        action("friends", lt(language, "Filtros amigos", "Friend filters", "Filtros amigos"), "filters") {
            showSavedFiltersOverlay(com.mewname.app.domain.FilterScreen.FRIENDS)
        }
        action("stop", lt(language, "Remover sobreposição", "Remove overlay", "Quitar superposición"), "stop") { stopOverlayService() }
        if (LogOptionsSettings.enabled(this)) {
            action(BubbleActionSettings.NOTE, lt(language, "Registrar nota", "Record note", "Registrar nota"), "test") {
                showFeedbackNoteOverlay()
            }
        }
        bubbleAppShortcuts.forEach { shortcut ->
            action(shortcut.key, lt(language, shortcut.pt, shortcut.en, shortcut.es), shortcut.icon) {
                try {
                    if (shortcut.screen == AppScreen.CALENDAR) {
                        showCalendarOverlay()
                        return@action
                    }
                    if (shortcut.screen == AppScreen.COLLECTIONS) {
                        showCollectionOverlay()
                        return@action
                    }
                    val catalogSection = when (shortcut.screen) {
                        AppScreen.EGGS -> com.mewname.app.domain.LeekSection.EGGS
                        AppScreen.RESEARCH -> com.mewname.app.domain.LeekSection.RESEARCH
                        AppScreen.ROCKET -> com.mewname.app.domain.LeekSection.ROCKET
                        else -> null
                    }
                    if (catalogSection != null) {
                        showCatalogOverlay(catalogSection)
                        return@action
                    }
                    val destination = if (shortcut.url != null) {
                        Intent(Intent.ACTION_VIEW, android.net.Uri.parse(shortcut.url))
                    } else {
                        Intent(this, MainActivity::class.java).apply {
                            putExtra("BUBBLE_DESTINATION", shortcut.screen!!.name)
                            addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                        }
                    }
                    startActivity(destination.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                } catch (error: ActivityNotFoundException) {
                    Toast.makeText(this, lt(language, "Não foi possível abrir o atalho", "Could not open shortcut", "No se pudo abrir el acceso"),
                        Toast.LENGTH_SHORT).show()
                }
            }
        }
        // Callbacks are declared by feature; visual order always follows the trainer's list.
        actions.sortBy { allSelected.indexOf(it.tag as String) }
        actions.forEach { root.removeView(it); root.addView(it) }
        val bubbleScale = OverlaySizeSettings.scale(overlaySizePrefs, OverlaySizeSettings.BUBBLE)
        val bubbleIconSize = (resources.getDimensionPixelSize(R.dimen.overlay_bubble_icon_size) * bubbleScale).toInt()
        val bubblePadding = (resources.getDimensionPixelSize(R.dimen.overlay_bubble_padding) * bubbleScale).toInt()
        val center = ImageView(this).apply {
            setImageResource(R.drawable.mewname_logo)
            background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(Color.WHITE) }
            clipToOutline = true
            contentDescription = lt(language, "Fechar menu ou arrastar sobreposição",
                "Close menu or drag overlay", "Cerrar menú o arrastrar superposición")
            setOnClickListener { hideBubbleActions() }
        }
        root.addView(center, android.widget.FrameLayout.LayoutParams(bubbleIconSize, bubbleIconSize))
        center.setOnTouchListener(object : View.OnTouchListener {
            private var startX = 0
            private var startY = 0
            private var touchX = 0f
            private var touchY = 0f
            private var iconX = 0
            private var iconY = 0
            override fun onTouch(view: View, event: MotionEvent): Boolean {
                when (event.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        startX = anchor.x; startY = anchor.y
                        touchX = event.rawX; touchY = event.rawY
                        val layout = center.layoutParams as android.widget.FrameLayout.LayoutParams
                        iconX = layout.leftMargin; iconY = layout.topMargin
                    }
                    MotionEvent.ACTION_MOVE -> {
                        val dx = (event.rawX - touchX).toInt()
                        val dy = (event.rawY - touchY).toInt()
                        anchor.x = startX + dx; anchor.y = startY + dy
                        updateOverlayViewLayout(floatingButton, anchor)
                        val layout = center.layoutParams as android.widget.FrameLayout.LayoutParams
                        layout.leftMargin = iconX + dx; layout.topMargin = iconY + dy
                        center.layoutParams = layout
                        actions.forEach { it.visibility = View.INVISIBLE }
                    }
                    MotionEvent.ACTION_UP -> view.performClick()
                    MotionEvent.ACTION_CANCEL -> hideBubbleActions()
                }
                return true
            }
        })
        // The overlay window and this menu use different inset flags. Convert actual
        // screen coordinates rather than shifting/clamping the overlay's anchor.
        root.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
            if (center.tag != true && root.width > 0 && root.height > 0) {
                center.tag = true
                val origin = IntArray(2)
                val iconOrigin = IntArray(2)
                root.getLocationOnScreen(origin)
                val iconView = floatingButton?.findViewById<ImageView>(R.id.floating_icon)
                iconView?.getLocationOnScreen(iconOrigin)
                val cx = if (iconView != null) iconOrigin[0] - origin[0] + iconView.width / 2 else anchor.x + bubblePadding + bubbleIconSize / 2
                val cy = if (iconView != null) iconOrigin[1] - origin[1] + iconView.height / 2 else anchor.y + bubblePadding + bubbleIconSize / 2
                center.layoutParams = (center.layoutParams as android.widget.FrameLayout.LayoutParams).apply {
                    leftMargin = cx - bubbleIconSize / 2; topMargin = cy - bubbleIconSize / 2
                }
                @Suppress("DEPRECATION")
                val safeTop = root.rootWindowInsets?.systemWindowInsetTop ?: 0
                @Suppress("DEPRECATION")
                val safeBottom = root.rootWindowInsets?.systemWindowInsetBottom ?: 0
                @Suppress("DEPRECATION")
                val safeLeft = root.rootWindowInsets?.systemWindowInsetLeft ?: 0
                @Suppress("DEPRECATION")
                val safeRight = root.rootWindowInsets?.systemWindowInsetRight ?: 0
                val usableWidth = (root.width - safeLeft - safeRight).coerceAtLeast(dp(72))
                val usableHeight = (root.height - safeTop - safeBottom).coerceAtLeast(dp(72))
                var contentHeight = usableHeight
                fun place() = BubbleMenuPlacement.positions(
                    usableWidth, contentHeight, cx - safeLeft, cy - safeTop, dp(56), dp(8), actions.size
                )
                var positions = place()
                // Very short windows (e.g. split screen) keep all shortcuts in the same
                // window, scrolling the arcs instead of clipping or shrinking touch areas.
                while (positions.size < actions.size) {
                    contentHeight += dp(64)
                    positions = place()
                }
                if (contentHeight > usableHeight) {
                    val content = android.widget.FrameLayout(this).apply {
                        setOnClickListener { hideBubbleActions() }
                    }
                    actions.forEach { root.removeView(it); content.addView(it) }
                    val scroll = android.widget.ScrollView(this).apply {
                        addView(content, android.widget.FrameLayout.LayoutParams(usableWidth, contentHeight))
                    }
                    root.addView(scroll, 0, android.widget.FrameLayout.LayoutParams(usableWidth, usableHeight).apply {
                        leftMargin = safeLeft; topMargin = safeTop
                    })
                } else {
                    positions = positions.map { (x, y) -> x + safeLeft to y + safeTop }
                }
                actions.forEachIndexed { index, view ->
                    view.layoutParams = (view.layoutParams as android.widget.FrameLayout.LayoutParams).apply {
                        leftMargin = positions[index].first
                        topMargin = positions[index].second
                    }
                }
            }
        }
        bubbleMenuView = root
        addOverlayView(root, WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN, PixelFormat.TRANSLUCENT
        ).apply { gravity = Gravity.TOP or Gravity.START })
        root.requestFocus()
    }
    private fun showDismissTarget() {
        if (dismissTargetView != null) return

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            y = 36
        }

        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(0, 24, 0, 24)
            setBackgroundColor(Color.argb(80, 0, 0, 0))
        }

        val target = TextView(this).apply {
            text = "X"
            textSize = 24f
            setTypeface(typeface, Typeface.BOLD)
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.argb(220, 210, 48, 48))
                setStroke(4, Color.WHITE)
            }
            layoutParams = LinearLayout.LayoutParams(124, 124)
        }

        container.addView(target)
        dismissTargetView = container
        addOverlayView(container, params)
        updateDismissTargetHighlight(false)
    }

    private fun hideDismissTarget() {
        dismissTargetView?.let {
            try {
                detachOverlay(it)
            } catch (_: Exception) {
            }
        }
        dismissTargetView = null
    }

    private fun updateDismissTargetHighlight(isActive: Boolean) {
        val container = dismissTargetView as? LinearLayout ?: return
        val target = container.getChildAt(0) as? TextView ?: return
        target.scaleX = if (isActive) 1.18f else 1f
        target.scaleY = if (isActive) 1.18f else 1f
        target.alpha = if (isActive) 1f else 0.92f
        (target.background as? GradientDrawable)?.apply {
            setColor(if (isActive) Color.argb(235, 235, 58, 58) else Color.argb(220, 210, 48, 48))
        }
    }

    private fun isBubbleOverDismissTarget(
        bubbleParams: WindowManager.LayoutParams,
        bubbleView: View
    ): Boolean {
        val targetView = dismissTargetView ?: return false
        val location = IntArray(2)
        targetView.getLocationOnScreen(location)
        val targetRect = Rect(
            location[0],
            location[1],
            location[0] + targetView.width,
            location[1] + targetView.height
        )

        val bubbleCenterX = bubbleParams.x + (bubbleView.width / 2)
        val bubbleCenterY = bubbleParams.y + (bubbleView.height / 2)
        return targetRect.contains(bubbleCenterX, bubbleCenterY)
    }

    private fun setBubbleHiddenForCapture(hidden: Boolean) {
        dailyMissions.hideForCapture(hidden)
        val bubble = floatingButton ?: return
        bubble.visibility = if (hidden) View.INVISIBLE else View.VISIBLE
        bubble.isEnabled = !hidden
    }

    private fun launchPokemonGo() {
        val directIntent = packageManager.getLaunchIntentForPackage("com.nianticlabs.pokemongo")
        if (directIntent != null) {
            directIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            startActivity(directIntent)
            return
        }

        val launcherIntent = Intent(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_LAUNCHER)
        }
        val candidates = packageManager.queryIntentActivities(launcherIntent, 0)
        val bestMatch = candidates.firstOrNull { info ->
            val label = info.loadLabel(packageManager)?.toString().orEmpty()
            val packageName = info.activityInfo?.packageName.orEmpty()
            label.contains("Pokemon GO", ignoreCase = true) ||
                label.contains("Pokémon GO", ignoreCase = true) ||
                packageName.contains("pokemongo", ignoreCase = true)
        }

        if (bestMatch != null) {
            val fallbackIntent = packageManager.getLaunchIntentForPackage(bestMatch.activityInfo.packageName)
            if (fallbackIntent != null) {
                fallbackIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                startActivity(fallbackIntent)
                return
            }
        }

        Toast.makeText(this, "Pokemon GO nao encontrado neste aparelho.", Toast.LENGTH_SHORT).show()
    }

    private fun captureAndProcess() {
        profileFeedbackView?.let(::detachOverlay)
        profileFeedbackView = null
        hideBubbleActions()
        if (isCaptureInProgress) return

        if (!Settings.canDrawOverlays(this)) {
            closeBubbleForPermissionLoss(
                overlayPermissionLost = true,
                reason = "Permissao de sobreposicao revogada durante a captura"
            )
            return
        }

        val reader = captureSession.imageReader ?: run {
            closeBubbleForPermissionLoss(
                overlayPermissionLost = false,
                reason = "Sessao de captura indisponivel"
            )
            return
        }

        val captureStarted = android.os.SystemClock.elapsedRealtime()
        isCaptureInProgress = true
        removeResultsOverlay()
        captureSession.drainPendingFrames(reader)
        setBubbleHiddenForCapture(true)
        // A removed window keeps playing its exit animation on screen. That includes a review closed by
        // the very touch on the bubble and the windows closed just above, so check the removal time.
        val closingAppWindow = android.os.SystemClock.elapsedRealtime() - lastOverlayDetachedAt < CAPTURE_RECENT_CLOSE_MS
        // Hiding the bubble reaches the composed screen within a couple of vsyncs; accept the first
        // frame composed after that. A closing review/menu window animates out, so it keeps the full delay.
        val settleNanos = if (closingAppWindow) CAPTURE_AFTER_HIDE_DELAY_MS * 1_000_000L
            else CAPTURE_HIDE_SETTLE_FRAMES * displayFrameIntervalNanos()
        val hiddenAfter = System.nanoTime() + settleNanos
        val timeoutMs = if (closingAppWindow) CAPTURE_AFTER_HIDE_DELAY_MS + CAPTURE_CLOSING_WINDOW_EXTRA_MS
            else CAPTURE_AFTER_HIDE_DELAY_MS
        captureSession.acquireFrameAfter(reader, hiddenAfter, timeoutMs, mainHandler) { image ->
            setBubbleHiddenForCapture(false)

            if (image == null) {
                isCaptureInProgress = false
                Toast.makeText(this, "Falha momentanea na captura. Tente novamente.", Toast.LENGTH_SHORT).show()
                return@acquireFrameAfter
            }
            Log.d(TAG, "Capture frame after hide: ${(image.timestamp - hiddenAfter) / 1_000_000}ms past settle; waited ${android.os.SystemClock.elapsedRealtime() - captureStarted}ms")

            try {
                val bitmap = captureSession.copyBitmap(image)

                processCapturedBitmap(bitmap, captureStarted)
            } catch (e: Exception) {
                Log.e(TAG, "Falha ao processar bitmap capturado", e)
                isCaptureInProgress = false
                Toast.makeText(this, "Falha ao processar a captura.", Toast.LENGTH_SHORT).show()
            } finally {
                image.close()
            }
        }
    }

    private fun displayFrameIntervalNanos(): Long {
        val refreshRate = (getSystemService(DISPLAY_SERVICE) as android.hardware.display.DisplayManager)
            .getDisplay(android.view.Display.DEFAULT_DISPLAY)?.refreshRate?.takeIf { it >= 30f } ?: 60f
        return (1_000_000_000L / refreshRate).toLong()
    }

    private fun processCapturedBitmap(bitmap: Bitmap, captureStarted: Long) {
        captureProcessingTask.launch(serviceScope) { request ->
            showLoadingOverlay()
            updateLoadingStatus(request, detail = "Extraindo texto da imagem")
            val started = android.os.SystemClock.elapsedRealtime()
            val readId = java.util.UUID.randomUUID().toString().take(8)
            val timings = mutableListOf<String>()
            var checkpointStarted = captureStarted
            var outcome = "success"
            fun checkpoint(stage: String) {
                val now = android.os.SystemClock.elapsedRealtime()
                val entry = "$stage: ${now - checkpointStarted}ms"
                timings += entry
                Log.d(TAG, "Read[$readId] $entry")
                checkpointStarted = now
            }
            Log.d(TAG, "Read[$readId] start version=${BuildConfig.VERSION_NAME}; image=${bitmap.width}x${bitmap.height}")
            checkpoint("Captura")
            runCatching {
                var ocrResult = withTimeoutOrNull(14000L) { ocrEngine.extractText(bitmap) }
                    ?: throw IllegalStateException("Tempo limite ao extrair texto da imagem")
                request.ensureCurrent()
                Log.d(TAG, "OCR text: ${android.os.SystemClock.elapsedRealtime() - started}ms; lines=${ocrResult.blocks.sumOf { it.lines.size }}")
                checkpoint("OCR principal")
                lastNoteCapture = if (LogOptionsSettings.enabled(this@OverlayService)) NoteCapture(
                    System.currentTimeMillis(), bitmap, ocrResult.fullText, buildOcrLineLogs(ocrResult)) else null
                updateLoadingStatus(request, detail = "Identificando tela e batalha")
                var readTarget = kotlinx.coroutines.withContext(Dispatchers.IO) {
                    com.mewname.app.domain.BubbleScreenRouter.route(this@OverlayService, ocrResult) { stage, millis ->
                        Log.d(TAG, "Read[$readId] Route/$stage: ${millis}ms")
                    }
                }
                val initialRaid = (readTarget as? com.mewname.app.domain.BubbleScreenRouter.Target.Battle)?.advice
                if (initialRaid?.mode == com.mewname.app.domain.BattleMode.RAID &&
                    (initialRaid.bossName == null || initialRaid.raidLevel == null)) {
                    val cpRefined = withTimeoutOrNull(3000L) { ocrEngine.refineRaidCp(ocrResult) } ?: ocrResult
                    val refined = withTimeoutOrNull(3000L) { ocrEngine.refineRaidName(cpRefined) } ?: cpRefined
                    request.ensureCurrent()
                    if (refined != null && refined != ocrResult) {
                        ocrResult = refined
                        readTarget = kotlinx.coroutines.withContext(Dispatchers.IO) {
                            com.mewname.app.domain.BubbleScreenRouter.route(this@OverlayService, ocrResult)
                        }
                    }
                }
                request.ensureCurrent()
                checkpoint("Roteamento")
                Log.d(TAG, "Read[$readId] target=${readTarget.javaClass.simpleName}")
                if (readTarget == com.mewname.app.domain.BubbleScreenRouter.Target.Trainer) {
                    val profile = kotlinx.coroutines.withContext(Dispatchers.Default) {
                        TrainerScreenReader.parse(this@OverlayService, ocrResult)
                    }
                    val experienceSaved = TrainerScreenReader.save(this@OverlayService, profile)
                    val qrSaved = if (profile.friendCode != null) TrainerScreenReader.saveQr(this@OverlayService, ocrResult) else false
                    val log = profileReadDiagnostics(ocrResult, "sobreposição_perfil",
                        android.os.SystemClock.elapsedRealtime() - started, savedAppLanguage(this@OverlayService).toString(),
                        profile, profile) + "\nqr_salvo=" + qrSaved
                    getSharedPreferences("trainer_profile", 0).edit().putString("last_read_log", log).apply()
                    if (profile.totalExperience != null && !experienceSaved) {
                        Toast.makeText(this@OverlayService, "Leia primeiro o topo do perfil com o nome; depois role até Total de PE e leia novamente.", Toast.LENGTH_LONG).show()
                    } else if (experienceSaved || qrSaved || listOf(profile.name, profile.level, profile.team, profile.friendCode).any { it != null }) {
                        showProfileUpdatedFeedback()
                    }
                    return@runCatching
                }
                (readTarget as? com.mewname.app.domain.BubbleScreenRouter.Target.Encounter)?.reading?.let { reading ->
                    showEncounterIvOverlay(reading)
                    return@runCatching
                }
                val catalogCapture = (readTarget as? com.mewname.app.domain.BubbleScreenRouter.Target.Catalog)?.capture
                if (catalogCapture != null) {
                    showCatalogOverlay(catalogCapture.section, catalogCapture)
                    return@runCatching
                }
                val rawBattleAdvice = (readTarget as? com.mewname.app.domain.BubbleScreenRouter.Target.Battle)?.advice
                if (rawBattleAdvice != null) {
                    Log.d(TAG, "Read[$readId] battle=${rawBattleAdvice.mode}; boss=${rawBattleAdvice.bossName}; tier=${rawBattleAdvice.raidLevel}")
                    lastBattleLogSnapshot = BattleLogSnapshot(
                        capturedAtMillis = System.currentTimeMillis(),
                        bitmapWidth = bitmap.width, bitmapHeight = bitmap.height,
                        stage = "full", rawText = ocrResult.fullText,
                        ocrLineLogs = buildOcrLineLogs(ocrResult), advice = rawBattleAdvice
                    )
                    showBattleSuggestionsOverlay(rawBattleAdvice)
                    return@runCatching
                }
                (readTarget as? com.mewname.app.domain.BubbleScreenRouter.Target.Filters)?.screen?.let { screen ->
                    showSavedFiltersOverlay(screen)
                    return@runCatching
                }
                if (readTarget == com.mewname.app.domain.BubbleScreenRouter.Target.Unsupported) {
                    lastCapturedData = null
                    lastBubbleLogSnapshot = null
                    showUnsupportedBubbleScreenOverlay()
                    checkpoint("Tela nao reconhecida")
                    return@runCatching
                }
                var sizeRetries = 0
                // Optional refinement: the full-screen OCR already succeeded, so a slow size confirmation keeps it
                // instead of discarding the whole read, as the CP refinement below does.
                val refinedSize = withTimeoutOrNull(14_000L) {
                    ocrEngine.refineSizeBadges(ocrResult) { sizeRetries++ }
                }
                if (refinedSize != null) ocrResult = refinedSize
                request.ensureCurrent()
                checkpoint(if (refinedSize != null) "Tamanho ($sizeRetries recortes)" else "Tamanho (tempo limite)")
                var stageName = "Preparando leitura"
                ocrResult = withTimeoutOrNull(3000L) { ocrEngine.refinePokemonCp(ocrResult) } ?: ocrResult
                request.ensureCurrent()
                val parsed = withTimeoutOrNull(25_000L) {
                    kotlinx.coroutines.runInterruptible(Dispatchers.Default) {
                        parser.parse(this@OverlayService, ocrResult) { step ->
                            request.ensureCurrent()
                            checkpoint(stageName)
                            stageName = step
                            updateLoadingStatus(request, detail = step)
                        }
                    }
                } ?: throw IllegalStateException("Tempo limite ao analisar os dados da imagem")
                request.ensureCurrent()
                checkpoint(stageName)
                if (BuildConfig.DEBUG) Log.d(TAG, "Pokemon level: name=${parsed.pokemonName}; cp=${parsed.levelDebugInfo?.cp}; level=${parsed.level}; evidence=${parsed.levelDebugInfo}")
                updateLoadingStatus(request, detail = "Montando nomes sugeridos")
                val merged = sessionMerger.mergeIfSamePokemon(parsed, lastCapturedData)
                lastCapturedData = merged
                val finalOcr = ocrResult
                // Background crop, preset decoding, naming and battle data stay off the main thread.
                val (savedConfigs, generatedResults, battleAdvice) = kotlinx.coroutines.withContext(Dispatchers.Default) {
                    com.mewname.app.domain.LearnedBackgroundStore.remember(bitmap, parsed, merged)
                    val configs = loadSavedConfigs()
                    val results = configs.mapNotNull { config ->
                        val generatedName = generator.generate(merged, config).trim()
                        generatedName.takeIf { it.isNotEmpty() }?.let { config.name to it }
                    }
                    Triple(configs, results, BattleAdvisor.adviceFor(
                        context = this@OverlayService,
                        data = merged,
                        rawText = finalOcr.fullText
                    ))
                }
                request.ensureCurrent()

                val reviewFields = ReviewPolicy.reviewableFields(savedConfigs)
                val needsReview = ReviewPolicy.shouldOpenReview(merged, reviewFields)
                checkpoint("Nomes e sugestoes")
                lastBubbleLogSnapshot = BubbleLogSnapshot(
                    capturedAtMillis = System.currentTimeMillis(),
                    bitmapWidth = bitmap.width,
                    bitmapHeight = bitmap.height,
                    rawText = ocrResult.fullText,
                    ocrLineLogs = buildOcrLineLogs(ocrResult),
                    parsedData = merged,
                    capturedData = parsed,
                    analysisTimings = timings.toList(),
                    reviewableFields = reviewFields,
                    generatedResults = generatedResults
                )
                val hasIdentifiedPokemon = !merged.pokemonName.isNullOrBlank() || !merged.candyFamilyName.isNullOrBlank()
                if (battleAdvice != null) {
                    lastBattleLogSnapshot = BattleLogSnapshot(
                        capturedAtMillis = System.currentTimeMillis(),
                        bitmapWidth = bitmap.width,
                        bitmapHeight = bitmap.height,
                        stage = "full",
                        rawText = ocrResult.fullText,
                        ocrLineLogs = buildOcrLineLogs(ocrResult),
                        advice = battleAdvice
                    )
                    showBattleSuggestionsOverlay(battleAdvice)
                } else if (!hasIdentifiedPokemon) {
                    showUnsupportedBubbleScreenOverlay()
                } else if (needsReview || generatedResults.isNotEmpty()) {
                    showReviewOverlay(merged, reviewFields, savedConfigs, bitmap)
                } else {
                    showResultsOverlay(generatedResults)
                }

                checkpoint("Abertura da janela")
                lastBubbleLogSnapshot = lastBubbleLogSnapshot?.copy(analysisTimings = timings.toList())
                isCaptureInProgress = false
                removeLoadingOverlay()
            }.onFailure { error ->
                outcome = if (error is CancellationException) "cancelled" else "error"
                if (request.isCurrent && error !is CancellationException) {
                    Log.e(TAG, "Falha no OCR da sobreposição", error)
                    Toast.makeText(this@OverlayService, "Nao foi possivel ler a imagem.", Toast.LENGTH_SHORT).show()
                }
            }.also {
                checkpoint("Finalizacao ($outcome)")
                Log.d(TAG, "Read[$readId] total=${android.os.SystemClock.elapsedRealtime() - captureStarted}ms; outcome=$outcome")
                // An older read must never remove the next read's loading window.
                if (request.isCurrent) {
                    isCaptureInProgress = false
                    removeLoadingOverlay()
                }
            }
        }
    }

    private fun showProfileUpdatedFeedback() {
        profileFeedbackView?.let(::detachOverlay)
        val density = resources.displayMetrics.density
        val notice = TextView(this).apply {
            text = lt(savedAppLanguage(this@OverlayService), "✓ Perfil de treinador atualizado",
                "✓ Trainer profile updated", "✓ Perfil de entrenador actualizado")
            setTextColor(Color.WHITE)
            textSize = 16f
            gravity = Gravity.CENTER
            setPadding((20 * density).toInt(), (16 * density).toInt(), (20 * density).toInt(), (16 * density).toInt())
            background = GradientDrawable().apply {
                cornerRadius = 18 * density
                setColor(Color.rgb(51, 43, 86))
            }
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_YES
            accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
            setOnClickListener {
                detachOverlay(this)
                if (profileFeedbackView === this) profileFeedbackView = null
            }
        }
        profileFeedbackView = notice
        addOverlayView(notice, WindowManager.LayoutParams(
            resources.displayMetrics.widthPixels - (32 * density).toInt(),
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT
        ).apply { gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL; y = (64 * density).toInt() })
        mainHandler.postDelayed({
            detachOverlay(notice)
            if (profileFeedbackView === notice) profileFeedbackView = null
        }, 4500L)
    }
    private fun showLoadingOverlay() {
        removeLoadingOverlay()
        val density = resources.displayMetrics.density
        fun dp(value: Int) = (value * density).roundToInt()
        // A compact, non-modal window keeps the rest of the screen interactive.
        val params = WindowManager.LayoutParams(
            minOf(dp(280), (resources.displayMetrics.widthPixels - dp(32)).coerceAtLeast(1)),
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT
        ).apply { gravity = Gravity.CENTER }
        val ink = Color.rgb(39, 53, 73)
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(20), dp(20), dp(20), dp(8))
            background = GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                intArrayOf(Color.argb(210, 255, 255, 255), Color.argb(160, 228, 238, 255))
            ).apply {
                cornerRadius = dp(24).toFloat()
                setStroke(dp(1).coerceAtLeast(1), Color.argb(220, 255, 255, 255))
            }
            addView(ProgressBar(this@OverlayService).apply {
                isIndeterminate = true
                indeterminateTintList = android.content.res.ColorStateList.valueOf(Color.rgb(80, 105, 158))
            }, LinearLayout.LayoutParams(dp(28), dp(28)))
            addView(TextView(this@OverlayService).apply {
                text = "Analisando imagem"
                setTextColor(ink)
                textSize = 17f
                setTypeface(typeface, Typeface.BOLD)
                setPadding(0, dp(12), 0, dp(4))
                gravity = Gravity.CENTER
                loadingTitleView = this
            })
            addView(TextView(this@OverlayService).apply {
                text = "Preparando análise"
                setTextColor(ink)
                textSize = 13f
                gravity = Gravity.CENTER
                maxLines = 2
                ellipsize = android.text.TextUtils.TruncateAt.END
                loadingDetailView = this
            })
            addView(TextView(this@OverlayService).apply {
                text = "Cancelar"
                setTextColor(ink)
                textSize = 13f
                gravity = Gravity.CENTER
                minHeight = dp(48)
                minWidth = dp(96)
                setPadding(dp(12), dp(4), dp(12), 0)
                isClickable = true
                setOnClickListener { cancelCaptureProcessing() }
            })
        }
        if (addOverlayView(layout, params)) loadingView = layout
    }
    private fun cancelCaptureProcessing() {
        captureProcessingTask.cancel()
        isCaptureInProgress = false
        removeLoadingOverlay()
        Toast.makeText(this, lt(savedAppLanguage(this), "Processo cancelado.", "Process cancelled.", "Proceso cancelado."), Toast.LENGTH_SHORT).show()
    }

    private fun removeLoadingOverlay() {
        loadingView?.let {
            try { detachOverlay(it) } catch (_: Exception) {}
        }
        loadingView = null
        loadingTitleView = null
        loadingDetailView = null
    }

    private fun updateLoadingStatus(request: CurrentReadTask.Request, title: String? = null, detail: String) {
        mainHandler.post {
            if (!request.isCurrent) return@post
            title?.let { loadingTitleView?.text = it }
            loadingDetailView?.text = detail
        }
    }

    private fun loadSavedConfigs(): List<NamingConfig> {
        val prefs = getSharedPreferences("mewname_prefs", Context.MODE_PRIVATE)
        val jsonString = prefs.getString(SAVED_PRESETS_KEY, null) ?: return defaultNamingConfigs()
        return runCatching { decodeSavedPresets(jsonString).configs }
            .map(::ensureBuiltInNamingConfigs)
            .getOrElse { defaultNamingConfigs() }
    }

    private fun showResultsOverlay(
        results: List<Pair<String, String>>,
        onOpenReview: (() -> Unit)? = null
    ) {
        removeResultsOverlay()
        val presenter = OverlayResultsPresenter(this)
        val layout = presenter.createView(results, { name ->
            copyToClipboard(name)
            lastCapturedData?.let { data ->
                com.mewname.app.domain.LearnedBackgroundStore.onNameCopied(this, data, name, loadSavedConfigs())
            }
        }, ::removeResultsOverlay, onOpenReview)
        val params = presenter.layoutParams()
        val root = closeOnBack(layout, params)
        if (addOverlayView(root, params)) resultsView = root
    }

    private fun showSavedFiltersOverlay(screen: com.mewname.app.domain.FilterScreen) {
        if (closingForPermissionLoss) return
        removeResultsOverlay()
        val friends = screen == com.mewname.app.domain.FilterScreen.FRIENDS
        val filters = loadSavedFilters(this, if (friends) SAVED_PEOPLE_FILTERS_KEY else SAVED_POKEMON_FILTERS_KEY)
        var filtersBack: () -> Unit = { removeResultsOverlay() }
        val metrics = resources.displayMetrics
        val params = WindowManager.LayoutParams(
            minOf(metrics.widthPixels - (32 * metrics.density).toInt(), (560 * metrics.density).toInt()),
            WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_DIM_BEHIND or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT
        ).apply { gravity = Gravity.CENTER; dimAmount = 0.5f; softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE }
        val view = ComposeView(this).apply {
            setViewTreeLifecycleOwner(this@OverlayService)
            setViewTreeViewModelStoreOwner(this@OverlayService)
            setViewTreeSavedStateRegistryOwner(this@OverlayService)
            setOnKeyListener { _, key, event ->
                if (key == KeyEvent.KEYCODE_BACK && event.action == KeyEvent.ACTION_UP) {
                    removeResultsOverlay(); true
                } else false
            }
            setContent {
                val currentLanguage = rememberSavedAppLanguage(this@OverlayService)
                androidx.compose.runtime.CompositionLocalProvider(LocalAppLanguage provides currentLanguage) {
                    AppAppearanceTheme {
                        SavedFiltersOverlay(friends, filters, (metrics.heightPixels / metrics.density * 0.7f).dp,
                            onCopy = { value -> copyToClipboard(value); removeResultsOverlay() },
                            onClose = { removeResultsOverlay() },
                            onQuickEdit = { value -> showQuickFilterOverlay(value, screen) },
                            registerBackAction = { filtersBack = it })
                    }
                }
            }
        }
        closeOnBack(view, params) { filtersBack() }.let { root -> if (addOverlayView(root, params)) resultsView = root }
    }

    private fun showQuickFilterOverlay(value: String, screen: com.mewname.app.domain.FilterScreen) {
        if (closingForPermissionLoss) return
        removeResultsOverlay()
        val metrics = resources.displayMetrics
        val prefs = getSharedPreferences("mewname_prefs", 0)
        val width = minOf(metrics.widthPixels - (24 * metrics.density).toInt(), (380 * metrics.density).toInt())
        val params = WindowManager.LayoutParams(width, WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT).apply {
            gravity = Gravity.TOP or Gravity.LEFT
            x = prefs.getInt("quick_filter_x", (metrics.widthPixels - width) / 2).coerceIn(0, (metrics.widthPixels - width).coerceAtLeast(0))
            y = prefs.getInt("quick_filter_y", (metrics.heightPixels * .15f).toInt()).coerceIn(0, (metrics.heightPixels - (200 * metrics.density).toInt()).coerceAtLeast(0))
        }
        val view = ComposeView(this).apply {
            setViewTreeLifecycleOwner(this@OverlayService)
            setViewTreeViewModelStoreOwner(this@OverlayService)
            setViewTreeSavedStateRegistryOwner(this@OverlayService)
            setContent {
                val language = rememberSavedAppLanguage(this@OverlayService)
                androidx.compose.runtime.CompositionLocalProvider(LocalAppLanguage provides language) {
                    AppAppearanceTheme {
                        QuickFilterOverlay(value, onCopy = { copyToClipboard(it) },
                            onMove = { dx, dy ->
                                params.x = (params.x + dx.toInt()).coerceIn(0, (metrics.widthPixels - width).coerceAtLeast(0))
                                params.y = (params.y + dy.toInt()).coerceIn(0, (metrics.heightPixels - height).coerceAtLeast(0))
                                if (isAttachedToWindow) windowManager.updateViewLayout(this, params)
                            }, onMoveFinished = { prefs.edit().putInt("quick_filter_x", params.x).putInt("quick_filter_y", params.y).apply() }, onBack = { showSavedFiltersOverlay(screen) }, onClose = { removeResultsOverlay() })
                    }
                }
            }
        }
        if (addOverlayView(view, params)) resultsView = view
    }

    private fun showUnsupportedBubbleScreenOverlay() {
        removeResultsOverlay()

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_DIM_BEHIND,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.CENTER
            dimAmount = 0.6f
        }

        val view = ComposeView(this).apply {
            setViewTreeLifecycleOwner(this@OverlayService)
            setViewTreeViewModelStoreOwner(this@OverlayService)
            setViewTreeSavedStateRegistryOwner(this@OverlayService)
            setContent {
                val language = rememberSavedAppLanguage(this@OverlayService)
                androidx.compose.runtime.CompositionLocalProvider(LocalAppLanguage provides language) {
                    AppAppearanceTheme {
                        Box(Modifier.fillMaxWidth().padding(12.dp)) {
                            AppModalPanel(
                                title = lt(language, "Tela não reconhecida", "Screen not recognized", "Pantalla no reconocida"),
                                onClose = { removeResultsOverlay() },
                                content = {
                                    androidx.compose.material3.Text(lt(language,
                                        "Abra uma tela compatível no Pokémon GO e tente a leitura novamente. Consulte as funções da sobreposição na Ajuda do app.",
                                        "Open a supported Pokémon GO screen and try reading again. See the overlay features in the app Help.",
                                        "Abre una pantalla compatible en Pokémon GO e intenta leer de nuevo. Consulta las funciones de superposición en la Ayuda."))
                                }
                            )
                        }
                    }
                }
            }
        }
        val root = closeOnBack(view, params)
        if (addOverlayView(root, params)) resultsView = root
    }

    private fun showCalendarOverlay() {
        if (closingForPermissionLoss) return
        removeResultsOverlay()
        val params = WindowManager.LayoutParams(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY, WindowManager.LayoutParams.FLAG_DIM_BEHIND, PixelFormat.TRANSLUCENT)
            .apply { gravity = Gravity.CENTER; dimAmount = 0.5f }
        val view = ComposeView(this).apply {
            setViewTreeLifecycleOwner(this@OverlayService)
            setViewTreeViewModelStoreOwner(this@OverlayService)
            setViewTreeSavedStateRegistryOwner(this@OverlayService)
            setOnKeyListener { _, key, event ->
                if (key == KeyEvent.KEYCODE_BACK && event.action == KeyEvent.ACTION_UP) {
                    removeResultsOverlay(); true
                } else false
            }
            setContent {
                val language = rememberSavedAppLanguage(this@OverlayService)
                androidx.compose.runtime.CompositionLocalProvider(LocalAppLanguage provides language) {
                    AppAppearanceTheme {
                        Box(Modifier.fillMaxSize().padding(horizontal = 12.dp, vertical = 28.dp),
                            contentAlignment = androidx.compose.ui.Alignment.Center) {
                            androidx.compose.material3.Surface(Modifier.fillMaxWidth().fillMaxHeight(0.8f),
                                shape = androidx.compose.foundation.shape.RoundedCornerShape(26.dp)) {
                                CalendarScreen(onBack = { removeResultsOverlay() }, compactToday = true)
                            }
                        }
                    }
                }
            }
        }
        closeOnBack(view, params).let { root -> if (addOverlayView(root, params)) resultsView = root }
    }

    private fun showFeedbackNoteOverlay() {
        if (closingForPermissionLoss) return
        removeResultsOverlay()
        val capture = lastNoteCapture
        val params = WindowManager.LayoutParams(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY, WindowManager.LayoutParams.FLAG_DIM_BEHIND, PixelFormat.TRANSLUCENT)
            .apply {
                gravity = Gravity.CENTER; dimAmount = 0.5f
                softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
            }
        val view = ComposeView(this).apply {
            setViewTreeLifecycleOwner(this@OverlayService)
            setViewTreeViewModelStoreOwner(this@OverlayService)
            setViewTreeSavedStateRegistryOwner(this@OverlayService)
            setContent {
                val language = rememberSavedAppLanguage(this@OverlayService)
                androidx.compose.runtime.CompositionLocalProvider(LocalAppLanguage provides language) {
                    AppAppearanceTheme {
                        Box(Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 28.dp),
                            contentAlignment = androidx.compose.ui.Alignment.Center) {
                            FeedbackNotePanel(attachmentAvailable = capture != null, onClose = { removeResultsOverlay() }) { kind, text, attach ->
                                removeResultsOverlay()
                                saveFeedbackNote(kind, text, capture?.takeIf { attach })
                            }
                        }
                    }
                }
            }
        }
        closeOnBack(view, params).let { root -> if (addOverlayView(root, params)) resultsView = root }
    }

    private fun saveFeedbackNote(kind: FeedbackNoteKind, text: String, capture: NoteCapture?) {
        val language = savedAppLanguage(this)
        val attachment = capture?.let { FeedbackNoteAttachment(noteReadLog(it), it.bitmap) }
        serviceScope.launch {
            val saved = kotlinx.coroutines.withContext(Dispatchers.IO) {
                runCatching { FeedbackNoteStore.save(this@OverlayService, kind, text, "sobreposicao", attachment) }
            }
            saved.exceptionOrNull()?.let { Log.e(TAG, "Falha ao salvar nota", it) }
            Toast.makeText(this@OverlayService,
                if (saved.isSuccess) lt(language, "Nota salva.", "Note saved.", "Nota guardada.")
                else lt(language, "Não foi possível salvar a nota.", "Could not save the note.", "No se pudo guardar la nota."),
                Toast.LENGTH_SHORT).show()
        }
    }

    // The detailed export of the same read when one exists; otherwise the OCR lines of an unsupported screen.
    private fun noteReadLog(capture: NoteCapture): String {
        val bubble = lastBubbleLogSnapshot?.takeIf { it.capturedAtMillis >= capture.capturedAtMillis }
        val battle = lastBattleLogSnapshot?.takeIf { it.capturedAtMillis >= capture.capturedAtMillis }
        return when {
            battle != null && (bubble == null || battle.capturedAtMillis >= bubble.capturedAtMillis) -> buildBattleLogExport(battle)
            bubble != null -> buildBubbleLogExport(bubble)
            else -> buildString {
                appendLine("MewName - Leitura sem tela reconhecida")
                appendLine("Bitmap: ${capture.bitmap.width}x${capture.bitmap.height}")
                appendLine()
                appendLine("Linhas OCR")
                capture.ocrLineLogs.forEach(::appendLine)
                appendLine()
                appendLine("Texto OCR")
                append(capture.rawText)
            }
        }
    }

    /**
     * Height from the bottom of the display up to the status bar. The window is anchored to the bottom over the
     * navigation bar, so the display metrics height (without both bars) stopped it short of the top.
     */
    private fun collectionAvailableHeight(): Int {
        if (android.os.Build.VERSION.SDK_INT < 30) return resources.displayMetrics.heightPixels
        val windowMetrics = (getSystemService(WINDOW_SERVICE) as WindowManager).currentWindowMetrics
        val top = windowMetrics.windowInsets.getInsetsIgnoringVisibility(
            android.view.WindowInsets.Type.statusBars() or android.view.WindowInsets.Type.displayCutout()).top
        return windowMetrics.bounds.height() - top
    }

    private fun showCollectionOverlay() {
        if (closingForPermissionLoss) return
        removeResultsOverlay()
        val metrics = resources.displayMetrics
        val available = collectionAvailableHeight()
        val params = CollectionOverlayWindow.params(available, metrics.density)
        var backAction: () -> Unit = { removeResultsOverlay() }
        var root: View? = null
        val view = ComposeView(this).apply {
            setViewTreeLifecycleOwner(this@OverlayService)
            setViewTreeViewModelStoreOwner(this@OverlayService)
            setViewTreeSavedStateRegistryOwner(this@OverlayService)
            setOnKeyListener { _, key, event ->
                if (key == KeyEvent.KEYCODE_BACK && event.action == KeyEvent.ACTION_UP) {
                    backAction(); true
                } else false
            }
            setContent {
                val language = rememberSavedAppLanguage(this@OverlayService)
                androidx.compose.runtime.CompositionLocalProvider(LocalAppLanguage provides language) {
                    AppAppearanceTheme {
                        Box(Modifier.fillMaxSize().onPreviewKeyEvent { event ->
                            if (event.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_BACK) {
                                if (event.nativeKeyEvent.action == KeyEvent.ACTION_UP) backAction()
                                true
                            } else false
                        }) {
                            CollectionOverlayPanel(available,
                                onResize = { size ->
                                    CollectionOverlayWindow.resize(params, size, available, metrics.density)
                                    root?.let { updateOverlayViewLayout(it, params) }
                                }, onClose = { removeResultsOverlay() },
                                registerBackAction = { backAction = it })
                        }
                    }
                }
            }
        }
        closeOnBack(view, params) { backAction() }.let { wrapper ->
            root = wrapper
            if (addOverlayView(wrapper, params)) resultsView = wrapper
        }
    }

    private fun showEncounterIvOverlay(reading: com.mewname.app.domain.EncounterReading) {
        removeResultsOverlay()
        val params = WindowManager.LayoutParams(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY, WindowManager.LayoutParams.FLAG_DIM_BEHIND, PixelFormat.TRANSLUCENT)
            .apply { gravity = Gravity.CENTER; dimAmount = 0.5f }
        val view = ComposeView(this).apply {
            setViewTreeLifecycleOwner(this@OverlayService)
            setViewTreeViewModelStoreOwner(this@OverlayService)
            setViewTreeSavedStateRegistryOwner(this@OverlayService)
            setContent {
                val language = rememberSavedAppLanguage(this@OverlayService)
                androidx.compose.runtime.CompositionLocalProvider(LocalAppLanguage provides language, LocalAppButtonStyle provides true) {
                    AppAppearanceTheme {
                        Box(Modifier.fillMaxSize().padding(horizontal=10.dp,vertical=24.dp),contentAlignment=androidx.compose.ui.Alignment.BottomCenter) {
                            androidx.compose.material3.Surface(Modifier.fillMaxWidth().fillMaxHeight(0.92f),
                                shape=androidx.compose.foundation.shape.RoundedCornerShape(26.dp)) {
                                EncounterIvScreen(reading, onClose={removeResultsOverlay()})
                            }
                        }
                    }
                }
            }
        }
        closeOnBack(view, params).let { root -> if (addOverlayView(root, params)) resultsView = root }
    }
    private fun showRaidDetailsOverlay(advice: BattleAdvice) {
        removeResultsOverlay()
        val params = WindowManager.LayoutParams(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY, WindowManager.LayoutParams.FLAG_DIM_BEHIND, PixelFormat.TRANSLUCENT)
            .apply { gravity = Gravity.CENTER; dimAmount = 0.5f }
        val view = ComposeView(this).apply {
            setViewTreeLifecycleOwner(this@OverlayService)
            setViewTreeViewModelStoreOwner(this@OverlayService)
            setViewTreeSavedStateRegistryOwner(this@OverlayService)
            setContent {
                val language = rememberSavedAppLanguage(this@OverlayService)
                androidx.compose.runtime.CompositionLocalProvider(LocalAppLanguage provides language, LocalAppButtonStyle provides true) {
                    MaterialTheme {
                        Box(Modifier.fillMaxSize().padding(horizontal=10.dp,vertical=24.dp),contentAlignment=androidx.compose.ui.Alignment.BottomCenter) {
                            androidx.compose.material3.Surface(Modifier.fillMaxWidth().fillMaxHeight(0.92f),
                                shape=androidx.compose.foundation.shape.RoundedCornerShape(26.dp)) {
                                RaidDetailsScreen(advice.bossName.orEmpty(), bubble=true, raidScreenText=advice.raidScreenText, detectedRaidLevel=advice.raidLevel, ocrCandidates=advice.raidBossCandidates.map { com.mewname.app.domain.RaidChoice(it.first, it.second) }, onBack={removeResultsOverlay()})
                            }
                        }
                    }
                }
            }
        }
        closeOnBack(view, params).let { root -> if (addOverlayView(root, params)) resultsView = root }
    }
    private fun showBattleSuggestionsOverlay(advice: BattleAdvice) {
        if (advice.mode == BattleMode.RAID) {
            showRaidDetailsOverlay(advice)
            return
        }
        removeResultsOverlay()

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_DIM_BEHIND,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.CENTER
            dimAmount = 0.6f
        }
        val composeView = ComposeView(this).apply {
            setViewTreeLifecycleOwner(this@OverlayService)
            setViewTreeViewModelStoreOwner(this@OverlayService)
            setViewTreeSavedStateRegistryOwner(this@OverlayService)
            setContent {
                val language = rememberSavedAppLanguage(this@OverlayService)
                androidx.compose.runtime.CompositionLocalProvider(
                    LocalAppLanguage provides language,
                    LocalAppButtonStyle provides true
                ) {
                    MaterialTheme {
                        Box(
                            modifier = Modifier.fillMaxSize().padding(horizontal = 10.dp, vertical = 24.dp),
                            contentAlignment = androidx.compose.ui.Alignment.BottomCenter
                        ) {
                            androidx.compose.material3.Surface(
                                modifier = Modifier.fillMaxWidth().fillMaxHeight(0.94f),
                                shape = androidx.compose.foundation.shape.RoundedCornerShape(26.dp)
                            ) {
                                MaxBattleSuggestionsScreen(
                                    advice = advice,
                                    showLogAction = LogOptionsSettings.enabled(this@OverlayService),
                                    onCopy = { filter ->
                                        copyToClipboard(filter)
                                        Toast.makeText(this@OverlayService, lt(language, "Filtro copiado!", "Filter copied!", "¡Filtro copiado!"), Toast.LENGTH_SHORT).show()
                                    },
                                    onExportLog = { exportBattleLog() },
                                    onClose = { removeResultsOverlay() }
                                )
                            }
                        }
                    }
                }
            }
        }
        closeOnBack(composeView, params).let { root -> if (addOverlayView(root, params)) resultsView = root }
    }
    private fun showCatalogOverlay(
        section: com.mewname.app.domain.LeekSection,
        capture: com.mewname.app.domain.CatalogCapture? = null
    ) {
        if (closingForPermissionLoss) return
        removeResultsOverlay()
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_DIM_BEHIND, PixelFormat.TRANSLUCENT
        ).apply { gravity = Gravity.CENTER; dimAmount = 0.6f }
        val view = ComposeView(this).apply {
            setViewTreeLifecycleOwner(this@OverlayService)
            setViewTreeViewModelStoreOwner(this@OverlayService)
            setViewTreeSavedStateRegistryOwner(this@OverlayService)
            setContent {
                val language = rememberSavedAppLanguage(this@OverlayService)
                androidx.compose.runtime.CompositionLocalProvider(LocalAppLanguage provides language) {
                    AppAppearanceTheme {
                        Box(Modifier.fillMaxSize().padding(horizontal = 12.dp, vertical = 28.dp),
                            contentAlignment = androidx.compose.ui.Alignment.Center) {
                            androidx.compose.material3.Surface(
                                modifier = Modifier.fillMaxWidth().fillMaxHeight(0.9f),
                                shape = androidx.compose.foundation.shape.RoundedCornerShape(24.dp),
                                color = LocalAppAppearance.current.background.first(),
                                contentColor = LocalAppAppearance.current.text
                            ) {
                                LeekDuckScreen(section, onBack = { removeResultsOverlay() }, capture = capture, inOverlay = true)
                            }
                        }
                    }
                }
            }
        }
        closeOnBack(view, params).let { root -> if (addOverlayView(root, params)) resultsView = root }
    }
    private fun showReviewOverlay(
        parsed: com.mewname.app.model.PokemonScreenData,
        fields: List<NamingField>,
        configs: List<NamingConfig>,
        bitmap: Bitmap?
    ) {
        removeResultsOverlay()

        // The review window must occupy the screen so nested Compose pickers can expand above the card.
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_DIM_BEHIND or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.BOTTOM
            dimAmount = 0.6f
        }

        val composeView = ComposeView(this).apply {
            setViewTreeLifecycleOwner(this@OverlayService)
            setViewTreeViewModelStoreOwner(this@OverlayService)
            setViewTreeSavedStateRegistryOwner(this@OverlayService)
            setContent {
                val language = rememberSavedAppLanguage(this@OverlayService)
                androidx.compose.runtime.CompositionLocalProvider(LocalAppLanguage provides language) {
                AppAppearanceTheme {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 12.dp, vertical = 16.dp)
                    ) {
                        ReviewEditorCard(
                            initialData = parsed,
                            fields = fields,
                            configs = configs,
                            bitmap = bitmap,
                            useLogSelectionModal = true,
                            glassStyle = true,
                            onExportLog = { request, currentData ->
                                if (request.fields.isNotEmpty()) exportBubbleLog(request.fields, currentData, request)
                            },
                            onCancel = { removeResultsOverlay() },
                            onNameCopied = { reviewed, name ->
                                com.mewname.app.domain.LearnedBackgroundStore.onNameCopied(this@OverlayService, reviewed, name, configs)
                            },
                            onConfirm = { reviewed ->
                                lastCapturedData = reviewed
                                val results = configs.mapNotNull { config ->
                                    val generatedName = generator.generate(reviewed, config).trim()
                                    generatedName.takeIf { it.isNotEmpty() }?.let { config.name to it }
                                }
                                lastBubbleLogSnapshot = lastBubbleLogSnapshot?.copy(
                                    reviewedData = reviewed,
                                    generatedResults = results
                                )
                                removeResultsOverlay()
                            },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
                }
            }
        }

        closeOnBack(composeView, params).let { root -> if (addOverlayView(root, params)) resultsView = root }
    }

    /**
     * Window root that closes on Back when nothing inside handled it. Overlay windows have no Activity back
     * dispatcher, and a key listener on the content only runs when the content itself holds focus.
     */
    private fun closeOnBack(content: View, params: WindowManager.LayoutParams, onBack: () -> Unit = ::removeResultsOverlay): View =
        object : android.widget.FrameLayout(this) {
            // Handled before the content: Compose consumes Back to move its own focus, so waiting for the
            // content to decline it left the window open. The keyboard still closes first (IME stage).
            override fun dispatchKeyEvent(event: KeyEvent): Boolean {
                if (event.keyCode != KeyEvent.KEYCODE_BACK) return super.dispatchKeyEvent(event)
                if (event.action == KeyEvent.ACTION_UP && !event.isCanceled) onBack()
                return true
            }
        }.apply {
            // Compose creates its recomposer from the window root, so the wrapper needs the owners too.
            setViewTreeLifecycleOwner(this@OverlayService)
            setViewTreeViewModelStoreOwner(this@OverlayService)
            setViewTreeSavedStateRegistryOwner(this@OverlayService)
            // Fill the window rather than copying its size: windows resized later (Collection) must not
            // leave the content at the size they opened with. Wrapping windows keep wrapping their content.
            fun fill(size: Int) = if (size == WindowManager.LayoutParams.WRAP_CONTENT) size
                else android.widget.FrameLayout.LayoutParams.MATCH_PARENT
            addView(content, android.widget.FrameLayout.LayoutParams(fill(params.width), fill(params.height)))
        }

    private fun removeResultsOverlay() {
        resultsView?.let {
            try { detachOverlay(it) } catch (_: Exception) {}
        }
        resultsView = null
    }

    private fun copyToClipboard(text: String) {
        val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val clip = ClipData.newPlainText("Pokemon Name", text)
        clipboard.setPrimaryClip(clip)
    }

    private fun exportBubbleLog(selectedFields: Set<NamingField>? = null, currentData: PokemonScreenData? = null, request: ReviewLogRequest? = null) {
        if (request != null && request.fields.isEmpty()) return
        val snapshot = lastBubbleLogSnapshot
        if (snapshot == null) {
            Toast.makeText(this, "Nenhum log da sobreposição disponivel ainda.", Toast.LENGTH_SHORT).show()
            return
        }

        val exportText = buildBubbleLogExport(snapshot.copy(reviewedData = currentData ?: snapshot.reviewedData), selectedFields?.takeIf { it.isNotEmpty() }, request)
        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, "MewName - Log do modo sobreposição")
            putExtra(Intent.EXTRA_TEXT, exportText)
        }
        val chooser = Intent.createChooser(shareIntent, "Exportar log do modo sobreposição").apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        startActivity(chooser)
    }

    private fun exportBattleLog() {
        val snapshot = lastBattleLogSnapshot
        if (snapshot == null) {
            Toast.makeText(this, "Nenhum log de batalha disponivel ainda.", Toast.LENGTH_SHORT).show()
            return
        }

        val exportText = buildBattleLogExport(snapshot)
        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, "MewName - Log de batalha")
            putExtra(Intent.EXTRA_TEXT, exportText)
        }
        val chooser = Intent.createChooser(shareIntent, "Exportar log de batalha").apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        startActivity(chooser)
    }

    private fun buildBattleLogExport(snapshot: BattleLogSnapshot): String {
        return buildString {
            val formatter = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US)
            appendLine("MewName - Log de batalha")
            appendLine("Capturado em: ${formatter.format(Date(snapshot.capturedAtMillis))}")
            appendLine("Bitmap: ${snapshot.bitmapWidth}x${snapshot.bitmapHeight}")
            appendLine("Estagio OCR: ${snapshot.stage}")
            appendLine("Modo: ${if (snapshot.advice.mode == BattleMode.MAX) "Dynamax/Gigamax" else "Raid"}")
            appendLine("Chefe: ${snapshot.advice.bossName ?: "-"}")
            appendLine("Tipos: ${snapshot.advice.bossTypes.joinToString(" / ").ifBlank { "-" }}")
            appendLine("Fraquezas: ${snapshot.advice.weaknessTypes.joinToString(", ").ifBlank { "-" }}")
            appendLine("Filtro: ${snapshot.advice.copyText.ifBlank { "-" }}")
            appendLine()
            appendLine("Atacantes")
            snapshot.advice.suggestions.forEachIndexed { index, entry ->
                appendLine("${index + 1}. ${entry.name} [${entry.attackTypes.joinToString("/")}] termos=${entry.searchTerms.joinToString(",")}")
            }
            appendLine()
            appendLine("Defensores")
            snapshot.advice.defenderSuggestions.forEachIndexed { index, entry ->
                appendLine("${index + 1}. ${entry.name} [${entry.attackTypes.joinToString("/")}] termos=${entry.searchTerms.joinToString(",")}")
            }
            appendLine()
            appendLine("OCR bruto")
            appendLine(snapshot.rawText.ifBlank { "-" })
            if (snapshot.ocrLineLogs.isNotEmpty()) {
                appendLine()
                appendLine("Linhas OCR")
                snapshot.ocrLineLogs.forEach { line -> appendLine(line) }
            }
        }
    }

    private fun buildBubbleLogExport(
        snapshot: BubbleLogSnapshot,
        selectedFields: Set<NamingField>? = null,
        request: ReviewLogRequest? = null
    ): String {
        val relevantFields = ReviewFieldDiagnostics.fields(selectedFields)
        val filteredExport = !selectedFields.isNullOrEmpty()
        val includeScreenLogForFilteredExport = filteredExport && relevantFields.any {
            it == NamingField.MASTER_IV_BADGE || it == NamingField.SIZE || it in ivDebugFieldsForExport()
        }
        return buildString {
            val formatter = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US)
            appendLine("MewName - Log do modo sobreposição")
            appendLine("Formato de log: 3; versao=${BuildConfig.VERSION_NAME}; build=${BuildConfig.VERSION_CODE}; idioma=${savedAppLanguage(this@OverlayService)}")
            appendLine("Captura: ${snapshot.capturedAtMillis} | ${formatter.format(Date(snapshot.capturedAtMillis))} | ${snapshot.bitmapWidth}x${snapshot.bitmapHeight}")
            if (snapshot.analysisTimings.isNotEmpty()) appendLine("Tempos da leitura: ${snapshot.analysisTimings.joinToString("; ")}")
            if (selectedFields.isNullOrEmpty() || NamingField.LEGACY_MOVE in selectedFields || NamingField.LEGACY_MOVE_NAME in selectedFields) {
                val moveSpecies = reviewMoveSpecies(snapshot.reviewedData ?: snapshot.parsedData)
                appendLine("Ataques: especie solicitada=$moveSpecies; idioma=${savedAppLanguage(this@OverlayService)}")
                if (moveSpecies != null) {
                    runCatching { com.mewname.app.domain.PokemonMoveRepository.load(this@OverlayService, moveSpecies, savedAppLanguage(this@OverlayService)) }
                        .onSuccess { moves ->
                            appendLine("Rapidos disponiveis: ${moves.fastMoves}")
                            appendLine("Carregados disponiveis: ${moves.chargedMoves}")
                        }.onFailure { appendLine("Falha ao consultar ataques no momento da exportacao: ${it.message}") }
                }
            }
            val current = snapshot.reviewedData ?: snapshot.parsedData
            if (selectedFields.isNullOrEmpty() || NamingField.LEVEL in selectedFields) {
                val from = snapshot.parsedData.level
                val to = current.level
                appendLine("Nivel: inicial=$from; exibido=$to; simulacao normal (sem desconto/modificador de custo)")
                if (from != null && to != null && from in 1.0..51.0 && to in 1.0..51.0 && to > from) {
                    var step = from
                    while (step < to) {
                        appendLine("Fortalecer $step -> ${step + 0.5}: ${powerUpCostAtLevel(step)}")
                        step += 0.5
                    }
                    appendLine("Total: ${powerUpCostBetweenLevels(from, to)}")
                }
            }
            appendLine(ReviewFieldDiagnostics.render(ReviewFieldDiagnostics.collect(snapshot.capturedData, snapshot.parsedData, current, selectedFields)))
            if (selectedFields.isNullOrEmpty() || NamingField.PVP_RANK in selectedFields || NamingField.PVP_LEAGUE in selectedFields) {
                appendLine("Todas as celulas PvP (incluindo inelegiveis):")
                current.familyPvpRanks.forEach { rank ->
                    appendLine("${rank.pokemonName} / ${rank.league}: rankTeorico=${rank.rank}; permitido=${rank.eligible}; CPAtual=${current.cp}; nivelAtual=${current.level}; CPNaLiga=${rank.bestCp}; nivelNaLiga=${rank.bestLevel}; motivo=${rank.description}; produto=${rank.bestStatProduct}; referencia=${rank.stadiumUrl}")
                }
            }
            if (selectedFields.isNullOrEmpty() || NamingField.POKEMON_NAME in selectedFields) {
                appendLine("Familia consultada: ${com.mewname.app.domain.PokemonFamilySuggester().familyMembersFor(this@OverlayService, current.candyFamilyName, current.pokemonName)}")
                current.pokemonName?.let { appendLine("Nome canonico para estatisticas: ${com.mewname.app.domain.PvpRankCalculator().canonicalName(this@OverlayService, it)}") }
            }

            if (filteredExport) {
                appendLine("Blocos exportados: ${relevantFields.joinToString { it.name }}")
            }
            appendLine()

            if (request?.includeNames ?: !filteredExport) {
                appendLine()
                appendLine("Sugestoes de nome")
                loadSavedConfigs().forEach { config ->
                    appendLine("Preset: ${config.name}")
                    appendLine(generator.explain(current, config))
                }
            }

            if (request?.includeOcr ?: (!filteredExport || includeScreenLogForFilteredExport)) {
                appendLine()
                appendLine("OCR bruto")
                appendLine(snapshot.rawText.ifBlank { "-" })

                if (snapshot.ocrLineLogs.isNotEmpty()) {
                    appendLine()
                    appendLine("Linhas OCR")
                    snapshot.ocrLineLogs.forEach { line ->
                        appendLine(line)
                    }
                }
            }
        }
    }

    private fun StringBuilder.appendPokemonSection(
        title: String,
        data: PokemonScreenData,
        bitmapWidth: Int,
        bitmapHeight: Int,
        reviewableFields: List<NamingField>,
        includeAllWhenEmpty: Boolean
    ) {
        val includeAll = includeAllWhenEmpty && reviewableFields.isEmpty()
        fun wants(vararg fields: NamingField): Boolean = includeAll || fields.any { it in reviewableFields }
        val includeMasterIv = wants(NamingField.MASTER_IV_BADGE)

        appendLine(title)
        if (wants(NamingField.POKEMON_NAME, NamingField.CP, NamingField.LEVEL, NamingField.GENDER, NamingField.UNIQUE_FORM, NamingField.VIVILLON_PATTERN, NamingField.TYPE, NamingField.FAVORITE, NamingField.LUCKY, NamingField.SHADOW, NamingField.PURIFIED)) {
            if (wants(NamingField.POKEMON_NAME)) {
                appendLine("Pokemon: ${data.pokemonName ?: "-"}")
                appendLine("Familia doce: ${data.candyFamilyName ?: "-"}")
            }
            if (wants(NamingField.UNIQUE_FORM)) appendLine("Forma unica: ${data.uniqueForm ?: "-"}")
            if (wants(NamingField.VIVILLON_PATTERN)) appendLine("Padrão Vivillon: ${data.vivillonPattern?.label ?: "-"}")
            if (wants(NamingField.CP)) appendLine("CP: ${data.cp ?: "-"}")
            if (wants(NamingField.LEVEL)) appendLine("Nivel: ${data.level ?: "-"}")
            if (wants(NamingField.GENDER)) appendLine("Genero: ${formatGenderForLog(data.gender)}")
            if (wants(NamingField.TYPE)) {
                appendLine("Tipo: ${listOfNotNull(data.type1, data.type2).joinToString("/").ifBlank { "-" }}")
            }
            if (wants(NamingField.FAVORITE)) appendLine("Favorito: ${formatBooleanForLog(data.isFavorite)}")
            if (wants(NamingField.LUCKY)) appendLine("Sortudo: ${formatBooleanForLog(data.isLucky)}")
            if (wants(NamingField.SHADOW)) appendLine("Sombrio: ${formatBooleanForLog(data.isShadow)}")
            if (wants(NamingField.PURIFIED)) appendLine("Purificado: ${formatBooleanForLog(data.isPurified)}")
        }
        if (wants(NamingField.IV_PERCENT, NamingField.IV_COMBINATION)) {
            appendLine("IV: ${data.attIv ?: "-"}/${data.defIv ?: "-"}/${data.staIv ?: "-"}")
            appendLine("IV %: ${data.ivPercent ?: "-"}")
        }
        if (includeMasterIv) {
            appendLine("IV Master: ${formatMasterIvBadgeForLog(data.masterIvBadgeMatch)}")
        }
        if (wants(NamingField.PVP_LEAGUE, NamingField.PVP_RANK)) {
            appendLine("PvP: ${data.pvpLeague?.name ?: "-"} | Rank: ${data.pvpRank ?: "-"} | Pokemon: ${data.pvpPokemonName ?: data.pokemonName ?: "-"}")
        }
        if (wants(NamingField.PVP_LEAGUE, NamingField.PVP_RANK) && data.pvpLeagueRanks.isNotEmpty()) {
            appendLine("PvP por liga:")
            data.pvpLeagueRanks.forEach { info ->
                appendLine(
                    "- ${info.league.name}: pokemon=${info.pokemonName ?: "-"} ${if (info.eligible) "rank=${info.rank ?: "-"} cp=${info.bestCp ?: "-"} nivel=${info.bestLevel ?: "-"}" else info.description}"
                )
                info.stadiumUrl?.let { url ->
                    appendLine("  Stadium: $url")
                }
            }
        }
        if (wants(NamingField.SIZE)) {
            appendLine("Tamanho: ${data.size.name}")
        }
        if (wants(NamingField.SPECIAL_BACKGROUND, NamingField.ADVENTURE_EFFECT, NamingField.EVOLVE_MARKER, NamingField.PURIFY_MARKER, NamingField.LEGACY_MOVE, NamingField.LEGACY_MOVE_NAME, NamingField.EVOLUTION_TYPE)) {
            appendLine("Flags: ${buildFlagSummary(data)}")
        }
        if (wants(NamingField.IV_PERCENT, NamingField.IV_COMBINATION) || includeMasterIv) {
            appendIvSection(data.ivDebugInfo, bitmapWidth, bitmapHeight)
        }
        appendAuxiliaryDebugSection(
            data = data,
            snapshotReviewFields = reviewableFields,
            bitmapWidth = bitmapWidth,
            bitmapHeight = bitmapHeight,
            includeAllWhenEmpty = includeAllWhenEmpty
        )
    }

    private fun StringBuilder.appendIvSection(
        info: IvDebugInfo?,
        bitmapWidth: Int,
        bitmapHeight: Int
    ) {
        appendLine("IV log")
        if (info == null) {
            appendLine("Appraisal detectada: false")
            appendLine("Leitura IV: sem debug disponivel")
            return
        }
        appendLine("Appraisal detectada: ${info.appraisalDetected}")
        appendLine("Barras detectadas: ${info.detectedBars}")
        appendLine("Confiavel: ${info.reliable}")
        appendLine("IV OCR: ${info.percentFromOcr ?: "-"}")
        appendLine("IV final: ${info.percentFinal ?: "-"}")
        appendLine("Atk ratio: ${info.attackRatio?.formatDebugValue() ?: "-"} -> ${info.attackDetected ?: "-"}")
        appendLine("Def ratio: ${info.defenseRatio?.formatDebugValue() ?: "-"} -> ${info.defenseDetected ?: "-"}")
        appendLine("HP ratio: ${info.staminaRatio?.formatDebugValue() ?: "-"} -> ${info.staminaDetected ?: "-"}")
        if (info.attackMeasurementDebug.isNotBlank()) appendLine("Atk dbg: ${info.attackMeasurementDebug}")
        if (info.defenseMeasurementDebug.isNotBlank()) appendLine("Def dbg: ${info.defenseMeasurementDebug}")
        if (info.staminaMeasurementDebug.isNotBlank()) appendLine("HP dbg: ${info.staminaMeasurementDebug}")
        debugRectSummary("Painel", info.appraisalPanelRect, bitmapWidth, bitmapHeight)?.let(::appendLine)
        debugRectSummary("Atk", info.attackBarRect, bitmapWidth, bitmapHeight)?.let(::appendLine)
        debugRectSummary("Def", info.defenseBarRect, bitmapWidth, bitmapHeight)?.let(::appendLine)
        debugRectSummary("HP", info.staminaBarRect, bitmapWidth, bitmapHeight)?.let(::appendLine)
        if (info.notes.isNotBlank()) appendLine("Obs IV: ${info.notes}")
    }

    private fun StringBuilder.appendSizeSection(
        data: PokemonScreenData,
        bitmapWidth: Int,
        bitmapHeight: Int
    ) {
        val info = data.sizeDebugInfo
        appendLine("Size dbg: detectado=${data.size.name} normalQuandoNenhumMarcado=${data.size == PokemonSize.NORMAL}")
        if (info == null) return
        if (info.candidateLines.isNotEmpty()) {
            appendLine("Size linhas: ${info.candidateLines.joinToString(" | ")}")
        }
        appendLine(
            "Size visual: tamanho=${info.visualSize?.name ?: "-"} ratio=${info.visualBadgeRatio?.formatDebugValue() ?: "-"} aspecto=${info.visualBadgeAspect?.formatDebugValue() ?: "-"} texto=${info.textMatch ?: "-"}"
        )
        debugRectSummary("Size selo", info.visualBadgeRect, bitmapWidth, bitmapHeight)?.let(::appendLine)
        if (info.notes.isNotBlank()) appendLine("Size obs: ${info.notes}")
    }

    private fun StringBuilder.appendAuxiliaryDebugSection(
        data: PokemonScreenData,
        snapshotReviewFields: List<NamingField>,
        bitmapWidth: Int,
        bitmapHeight: Int,
        includeAllWhenEmpty: Boolean
    ) {
        val includeAll = includeAllWhenEmpty && snapshotReviewFields.isEmpty()
        fun wants(field: NamingField) = includeAll || field in snapshotReviewFields
        val includeMasterIv = wants(NamingField.MASTER_IV_BADGE)
        data.levelDebugInfo?.let { info ->
            if (wants(NamingField.LEVEL)) {
                appendLine("Level dbg: ${formatLevelDebugSummary(info)}")
                if (info.notes.isNotBlank()) appendLine("Level obs: ${info.notes}")
            }
        }
        data.genderDebugInfo?.let { info ->
            if (wants(NamingField.GENDER)) {
                appendLine("Genero dbg: detectado=${formatGenderForLog(info.detectedGender)}")
                debugRectSummary("Genero", info.iconRect, bitmapWidth, bitmapHeight)?.let(::appendLine)
                if (info.notes.isNotBlank()) appendLine("Genero obs: ${info.notes}")
            }
        }
        data.attributeDebugInfo?.let { info ->
            if (
                wants(NamingField.TYPE) ||
                wants(NamingField.FAVORITE) ||
                wants(NamingField.LUCKY) ||
                wants(NamingField.SHADOW) ||
                wants(NamingField.PURIFIED)
            ) {
                appendLine(
                    "Atributos dbg: tipos=${info.detectedTypes.joinToString("/").ifBlank { "-" }} linhas=${info.typeRegionLines.joinToString(" | ").ifBlank { "-" }} favorito=${info.favoriteFilledMatch} ratio=${info.favoriteYellowRatio?.formatDebugValue() ?: "-"} purificadoTexto=${info.purifiedTextMatch} sortudoTexto=${data.backgroundDebugInfo?.luckyTextMatch ?: false} sortudoVisual=${data.backgroundDebugInfo?.luckyVisualMatch ?: false} sombraTexto=${data.backgroundDebugInfo?.shadowTextMatch ?: false} sombraParticulas=${data.backgroundDebugInfo?.shadowParticleMatch ?: false} sombraTextura=${data.backgroundDebugInfo?.shadowTextureMatch ?: false}"
                )
                if (info.notes.isNotBlank()) appendLine("Atributos obs: ${info.notes}")
            }
        }
        if (wants(NamingField.SIZE)) {
            appendSizeSection(data, bitmapWidth, bitmapHeight)
        }
        data.candyDebugInfo?.let { info ->
            if (wants(NamingField.POKEMON_NAME)) {
                val hasCandySignal = info.resolvedFamilyName != null || info.extractedFamilyRaw != null || info.notes.isNotBlank()
                if (hasCandySignal) {
                    appendLine("Candy dbg: linhas=${info.regionLineCount} familia=${info.resolvedFamilyName ?: "-"} raw=${info.extractedFamilyRaw ?: "-"}")
                }
                if (info.notes.isNotBlank()) appendLine("Candy obs: ${info.notes}")
            }
        }
        if (wants(NamingField.PVP_LEAGUE)) {
            val summary = data.pvpLeagueRanks.joinToString(" | ") { info ->
                "${info.league.name}:${info.pokemonName ?: "-"}#${info.rank ?: "-"}"
            }.ifBlank { "-" }
            appendLine("Liga PvP dbg: atual=${data.pvpLeague?.name ?: "-"} resumo=$summary")
        }
        data.masterIvBadgeDebugInfo?.let { info ->
            if (includeMasterIv) {
                appendLine(
                    "IV Master dbg: suportado=${info.supportedIvPercent} match=${formatMasterIvBadgeForLog(info.isBestMatch)} esperado=${info.expectedAttack ?: "-"}/${info.expectedDefense ?: "-"}/${info.expectedStamina ?: "-"} familia=${info.familyMembers.joinToString("/").ifBlank { "-" }}"
                )
                if (info.notes.isNotBlank()) appendLine("IV Master obs: ${info.notes}")
            }
        }
        if (wants(NamingField.PVP_RANK) && data.familyPvpRanks.isNotEmpty()) {
            val bestSpecies = data.familyPvpRanks
                .groupBy { it.pokemonName }
                .values
                .mapNotNull { ranks ->
                    ranks.filter { it.eligible && it.rank != null }
                        .minByOrNull { it.rank ?: Int.MAX_VALUE }
                        ?: ranks.firstOrNull()
                }
            if (bestSpecies.isNotEmpty()) {
                appendLine(
                    "Ranking PvP dbg: " + bestSpecies.joinToString(" | ") { info ->
                        "${info.pokemonName}:${info.league.name}#${info.rank ?: "-"}"
                    }
                )
            }
        }
        data.backgroundDebugInfo?.let { info ->
            if (wants(NamingField.SPECIAL_BACKGROUND) || data.hasSpecialBackground) {
                appendLine("Background dbg: ${formatBackgroundDebugSummary(info)}")
                if (info.notes.isNotBlank()) appendLine("Background obs: ${info.notes}")
            }
        }
        data.uniqueFormDebugInfo?.let { info ->
            if (wants(NamingField.UNIQUE_FORM) || !data.uniqueForm.isNullOrBlank()) {
                appendLine("Forma unica dbg: categoria=${info.category ?: "-"} melhor=${info.bestLabel ?: "-"} arquivo=${info.bestReferenceName ?: "-"} distancia=${info.bestDistance?.formatDebugValue() ?: "-"} aceita=${info.accepted}")
                debugRectSummary("Forma unica", info.bestCandidateRect, bitmapWidth, bitmapHeight)?.let(::appendLine)
                info.candidateRects.take(4).forEachIndexed { index, rect ->
                    debugRectSummary("Forma unica cand${index + 1}", rect, bitmapWidth, bitmapHeight)?.let(::appendLine)
                }
                if (info.notes.isNotBlank()) appendLine("Forma unica obs: ${info.notes}")
            }
        }
        data.vivillonDebugInfo?.let { info ->
            if (wants(NamingField.VIVILLON_PATTERN)) {
                appendLine(
                    "Vivillon dbg: detectado=${data.vivillonPattern?.label ?: "-"} melhor=${info.bestReferenceName ?: "-"} dist=${info.bestDistance?.formatDebugValue() ?: "-"} segunda=${info.secondReferenceName ?: "-"} dist2=${info.secondDistance?.formatDebugValue() ?: "-"} aceita=${info.accepted} refsDir=unique_pokemon_refs/vivillon"
                )
                debugRectSummary("Vivillon", info.bestCandidateRect, bitmapWidth, bitmapHeight)?.let(::appendLine)
                info.candidateRects.take(4).forEachIndexed { index, rect ->
                    debugRectSummary("Vivillon cand${index + 1}", rect, bitmapWidth, bitmapHeight)?.let(::appendLine)
                }
                if (info.notes.isNotBlank()) appendLine("Vivillon obs: ${info.notes}")
            }
        }
        data.adventureEffectDebugInfo?.let { info ->
            if (wants(NamingField.ADVENTURE_EFFECT) || data.hasAdventureEffect) {
                appendLine("Adventure dbg: ${formatAdventureDebugSummary(info)}")
                if (info.notes.isNotBlank()) appendLine("Adventure obs: ${info.notes}")
            }
        }
        data.legacyDebugInfo?.let { info ->
            if (wants(NamingField.LEGACY_MOVE) || wants(NamingField.LEGACY_MOVE_NAME) || data.hasLegacyMove) {
                if (wants(NamingField.LEGACY_MOVE_NAME)) {
                    appendLine("Ataque legado: ${info.matchedLegacyMove ?: "-"}")
                }
                appendLine("Legacy dbg: ${formatLegacyDebugSummary(info)}")
                if (info.notes.isNotBlank()) appendLine("Legacy obs: ${info.notes}")
            }
        }
        data.evolutionIconDebugInfo?.let { info ->
            if (wants(NamingField.EVOLUTION_TYPE) || info.detectedFlags.isNotEmpty()) {
                appendLine("Icons dbg: ${formatEvolutionIconDebugSummary(info)}")
                if (info.notes.isNotBlank()) appendLine("Icons obs: ${info.notes}")
            }
        }
    }

    private fun formatLevelDebugSummary(info: LevelDebugInfo): String {
        return buildList {
            add("fonte=${info.source.ifBlank { "-" }}")
            add("final=${info.finalLevel ?: "-"}")
            info.ocrLevel?.let { add("ocr=$it") }
            info.curveLevel?.let { add("curva=$it") }
            info.hpLevel?.let { add("hp=$it") }
            info.cp?.let { add("cp=$it") }
            info.maxHp?.let { add("hpMax=$it") }
            info.pokemonName?.takeIf { it.isNotBlank() }?.let { add("pokemon=$it") }
            if (listOf(info.attackIv, info.defenseIv, info.staminaIv).any { it != null }) {
                add("iv=${info.attackIv ?: "-"}/${info.defenseIv ?: "-"}/${info.staminaIv ?: "-"}")
            }
        }.joinToString(" ")
    }

    private fun formatBackgroundDebugSummary(info: BackgroundDebugInfo): String {
        val signals = buildList {
            if (info.textMatch) add("texto")
            if (info.topRegionMatch) add("topo")
            if (info.eventBadgeVisualMatch) add("selo")
            if (info.referenceDecision == true) add("referencia")
            if (info.colorFallbackMatch) add("cor")
            if (info.luckyTextMatch || info.luckyVisualMatch) add("sortudo")
            if (info.shadowTextMatch || info.shadowParticleMatch || info.shadowTextureMatch) add("sombra")
            if (info.shinyParticleMatch) add("shiny")
        }.ifEmpty { listOf("nenhum") }
        return buildList {
            add("sinais=${signals.joinToString(",")}")
            if (info.referenceDecision != null) add("ref=${info.referenceDecision}")
            info.referenceName?.let { add("nome=$it") }
            info.referenceDistance?.let { add("dist=${it.formatDebugValue()}") }
            info.specialReferenceName?.let { add("special=$it") }
            info.specialReferenceDistance?.let { add("specialDist=${it.formatDebugValue()}") }
        }.joinToString(" ")
    }

    private fun formatAdventureDebugSummary(info: AdventureEffectDebugInfo): String {
        return buildList {
            info.matchedPokemon?.let { add("pokemon=$it") }
            info.matchedMove?.let { add("golpe=$it") }
            info.matchedEffectName?.let { add("efeito=$it") }
            info.matchedKeyword?.let { add("keyword=$it") }
            if (isEmpty()) add("sem sinal conclusivo")
        }.joinToString(" ")
    }

    private fun formatLegacyDebugSummary(info: LegacyDebugInfo): String {
        return buildList {
            info.matchedAgainstPokemon?.let { add("pokemon=$it") }
            info.matchedLegacyMove?.let { add("golpe=$it") }
            info.matchedKeyword?.let { add("keyword=$it") }
            if (isEmpty()) add("sem sinal conclusivo")
        }.joinToString(" ")
    }

    private fun formatEvolutionIconDebugSummary(info: EvolutionIconDebugInfo): String {
        return buildList {
            add("flags=${info.detectedFlags.joinToString(", ").ifBlank { "-" }}")
            info.megaKeyword?.let { add("mega=$it") }
            info.gigantamaxKeyword?.let { add("giga=$it") }
            info.dynamaxKeyword?.let { add("dyna=$it") }
        }.joinToString(" ")
    }

    private fun formatGenderForLog(gender: Gender): String {
        return when (gender) {
            Gender.MALE -> "♂"
            Gender.FEMALE -> "♀"
            Gender.GENDERLESS, Gender.UNKNOWN -> "-"
        }
    }

    private fun buildFlagSummary(data: PokemonScreenData): String {
        return buildList {
            if (data.isFavorite) add("favorite")
            if (data.isLucky) add("lucky")
            if (data.isShiny) add("shiny")
            if (data.isShadow) add("shadow")
            if (data.isPurified) add("purified")
            if (data.hasSpecialBackground) add("special_background")
            if (data.hasAdventureEffect) add("adventure_effect")
            if (data.shouldEvolve) add("evolve")
            if (data.shouldPurify) add("purify")
            if (data.hasLegacyMove) add("legacy_move")
            addAll(data.evolutionFlags.map { it.name.lowercase(Locale.US) })
        }.ifEmpty { listOf("none") }.joinToString(", ")
    }

    private fun formatBooleanForLog(value: Boolean): String = if (value) "Sim" else "Nao"

    private fun formatMasterIvBadgeForLog(value: Boolean?): String = when (value) {
        true -> "Sim"
        false -> "Nao"
        null -> "-"
    }

    private fun ivDebugFieldsForExport(): Set<NamingField> = setOf(
        NamingField.IV_PERCENT,
        NamingField.IV_COMBINATION
    )

    private fun buildOcrLineLogs(ocrResult: OcrResult): List<String> {
        return ocrResult.blocks
            .flatMap { it.lines }
            .mapIndexed { index, line ->
                val rect = line.boundingBox
                val rectSummary = if (rect != null) {
                    "x=${rect.left} y=${rect.top} w=${rect.width()} h=${rect.height()}"
                } else {
                    "sem-rect"
                }
                "${index + 1}. [$rectSummary] ${line.text.replace('\n', ' ')}"
            }
    }

    private fun debugRectSummary(
        label: String,
        rect: NormalizedDebugRect?,
        bitmapWidth: Int,
        bitmapHeight: Int
    ): String? {
        rect ?: return null
        val left = (rect.left * bitmapWidth).roundToInt()
        val top = (rect.top * bitmapHeight).roundToInt()
        val right = (rect.right * bitmapWidth).roundToInt()
        val bottom = (rect.bottom * bitmapHeight).roundToInt()
        val width = (right - left).coerceAtLeast(0)
        val height = (bottom - top).coerceAtLeast(0)
        return "$label px: x=$left y=$top w=$width h=$height"
    }

    private fun Float.formatDebugValue(): String = String.format(Locale.US, "%.3f", this)

    private fun Double.formatDebugValue(): String = String.format(Locale.US, "%.3f", this)

    private fun notifyCapturePermissionUnavailable() {
        closeBubbleForPermissionLoss(overlayPermissionLost = false, reason = "Permissao de captura indisponivel")
    }

    private fun detachOverlay(view: View) {
        overlayWindows.detachOverlay(view)
        lastOverlayDetachedAt = android.os.SystemClock.elapsedRealtime()
    }

    private fun shutdownOverlays() {
        closingForPermissionLoss = true
        bubbleActive.value = false
        overlaySizePrefs.unregisterOnSharedPreferenceChangeListener(overlaySizeListener)
        dailyMissions.close()
        mainHandler.removeCallbacksAndMessages(null)
        captureProcessingTask.cancel()
        serviceJob.cancel()
        lastNoteCapture = null
        isCaptureInProgress = false
        // Dispose Compose first so its popup windows are dismissed with their owner.
        (attachedOverlays.toList() + listOfNotNull(resultsView, loadingView, dismissTargetView, floatingButton))
            .distinct().forEach(::detachOverlay)
        resultsView = null
        loadingView = null
        dismissTargetView = null
        floatingButton = null
        bubbleMenuView = null
        profileFeedbackView = null
        loadingTitleView = null
        loadingDetailView = null
        captureSession.close()
    }

    private fun stopOverlayService() {
        shutdownOverlays()
        stopSelf()
    }

    override fun onDestroy() {
        shutdownOverlays()
        ocrEngine.close()
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_PAUSE)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_STOP)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_DESTROY)
        overlayViewModelStore.clear()
        super.onDestroy()
    }
}
