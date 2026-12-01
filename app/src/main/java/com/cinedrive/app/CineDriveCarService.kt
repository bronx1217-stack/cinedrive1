package com.cinedrive.app

import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.view.Surface
import androidx.car.app.AppManager
import androidx.car.app.CarAppService
import androidx.car.app.CarContext
import androidx.car.app.Screen
import androidx.car.app.Session
import androidx.car.app.SurfaceCallback
import androidx.car.app.SurfaceContainer
import androidx.car.app.model.Action
import androidx.car.app.model.ActionStrip
import androidx.car.app.model.CarIcon
import androidx.car.app.model.Template
import androidx.car.app.navigation.model.NavigationTemplate
import androidx.car.app.validation.HostValidator
import androidx.core.graphics.drawable.IconCompat
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

class CineDriveCarService : CarAppService() {

    override fun createHostValidator(): HostValidator {
        return HostValidator.ALLOW_ALL_HOSTS_VALIDATOR
    }

    override fun onCreateSession(): Session {
        return object : Session() {
            override fun onCreateScreen(intent: Intent): Screen {
                return CineDriveCarScreen(carContext)
            }
        }
    }
}

class CineDriveCarScreen(
    carContext: CarContext
) : Screen(carContext), DefaultLifecycleObserver {

    private val mainHandler = Handler(Looper.getMainLooper())
    private var activeCarSurface: Surface? = null

    private val surfaceCallback = object : SurfaceCallback {
        override fun onSurfaceAvailable(surfaceContainer: SurfaceContainer) {
            val surface = surfaceContainer.surface ?: return
            activeCarSurface = surface
            mainHandler.post {
                VideoPlayerManager.getOrCreatePlayer(carContext)
                VideoPlayerManager.attachCarSurface(surface)
            }
        }

        override fun onSurfaceDestroyed(surfaceContainer: SurfaceContainer) {
            val surface = surfaceContainer.surface ?: activeCarSurface
            activeCarSurface = null
            mainHandler.post {
                VideoPlayerManager.detachCarSurface(surface)
            }
        }
    }

    init {
        lifecycle.addObserver(this)
    }

    override fun onCreate(owner: LifecycleOwner) {
        VideoPlayerManager.getOrCreatePlayer(carContext)
        carContext.getCarService(AppManager::class.java).setSurfaceCallback(surfaceCallback)

        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                combine(
                    VideoPlayerManager.isPlaying,
                    VideoPlayerManager.activeVideoUri
                ) { _, _ -> Unit }
                    .collect {
                        invalidate()
                    }
            }
        }
    }

    override fun onDestroy(owner: LifecycleOwner) {
        carContext.getCarService(AppManager::class.java).setSurfaceCallback(null)
        VideoPlayerManager.detachCarSurface(activeCarSurface)
        activeCarSurface = null
    }

    override fun onGetTemplate(): Template {
        val isPlaying = VideoPlayerManager.isPlaying.value

        val playPauseAction = Action.Builder()
            .setTitle(if (isPlaying) "Pause" else "Play")
            .setIcon(
                CarIcon.Builder(
                    IconCompat.createWithResource(
                        carContext,
                        if (isPlaying) R.drawable.ic_pause else R.drawable.ic_play
                    )
                ).build()
            )
            .setOnClickListener {
                VideoPlayerManager.togglePlayPause()
                invalidate()
            }
            .build()

        val stopAction = Action.Builder()
            .setTitle("Stop")
            .setIcon(
                CarIcon.Builder(
                    IconCompat.createWithResource(carContext, R.drawable.ic_stop)
                ).build()
            )
            .setOnClickListener {
                VideoPlayerManager.stop()
                invalidate()
            }
            .build()

        val actionStrip = ActionStrip.Builder()
            .addAction(playPauseAction)
            .addAction(stopAction)
            .build()

        return NavigationTemplate.Builder()
            .setActionStrip(actionStrip)
            .build()
    }
}
