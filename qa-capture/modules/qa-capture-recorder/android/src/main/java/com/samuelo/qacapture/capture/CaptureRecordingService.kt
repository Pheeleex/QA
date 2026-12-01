package com.samuelo.qacapture.capture

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.MediaRecorder
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.provider.Settings
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.SystemClock
import android.util.DisplayMetrics
import android.util.Log
import android.view.WindowManager
import android.widget.Toast
import java.io.File
import java.util.UUID
import java.util.concurrent.Executors
import kotlin.math.roundToInt

internal data class CaptureSessionSnapshot(
  val isRecording: Boolean,
  val isPaused: Boolean = false,
  val elapsedMs: Long = 0L,
  val startedAt: Long? = null,
  val markers: List<CaptureMarker> = emptyList(),
  val clips: List<CaptureIssueClip> = emptyList(),
  val recovered: Boolean = false
)

class CaptureRecordingService : Service() {
  private var mediaProjection: MediaProjection? = null
  private var mediaRecorder: MediaRecorder? = null
  private var virtualDisplay: VirtualDisplay? = null
  private var session: CaptureSession? = null
  private var captureMetrics: CaptureMetrics? = null
  @Volatile
  private var sessionStartedElapsedMs = 0L
  private var currentSegmentStartedOffsetMs = 0L
  @Volatile
  private var pausedDurationMs = 0L
  @Volatile
  private var pauseStartedElapsedMs: Long? = null
  private var floatingControls: CaptureFloatingControls? = null
  private val mainHandler = Handler(Looper.getMainLooper())

  private val segmentRotation = object : Runnable {
    override fun run() {
      rotateSegment()
    }
  }

  private val projectionCallback = object : MediaProjection.Callback() {
    override fun onStop() {
      finishCapture(stopProjection = false) { _, _ -> stopSelf() }
    }
  }

  override fun onCreate() {
    super.onCreate()
    serviceInstance = this
  }

  override fun onBind(intent: Intent?): IBinder? = null

  override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
    when (intent?.action) {
      ACTION_START -> runCatching { startRecording(intent) }
        .onFailure { failToStart(it) }
      ACTION_STOP -> finishCapture(stopProjection = true) { _, _ -> stopSelf(startId) }
    }

    return START_NOT_STICKY
  }

  override fun onDestroy() {
    floatingControls?.dismiss()
    floatingControls = null
    if (isRecording) {
      isRecording = false
      mainHandler.removeCallbacks(segmentRotation)
      finishCurrentSegment(detachSurface = true)
      releaseProjection(stopProjection = true)
      isPaused = false
      pauseStartedElapsedMs = null
      session?.let {
        it.status = "interrupted"
        runCatching { CaptureSessionFiles.save(it) }
      }
    }
    if (serviceInstance === this) {
      serviceInstance = null
    }
    super.onDestroy()
  }

  private fun startRecording(intent: Intent) {
    if (isRecording) return

    isPaused = false

    val resultCode = intent.getIntExtra(EXTRA_RESULT_CODE, 0)
    val resultData = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
      intent.getParcelableExtra(EXTRA_RESULT_DATA, Intent::class.java)
    } else {
      @Suppress("DEPRECATION")
      intent.getParcelableExtra(EXTRA_RESULT_DATA)
    } ?: throw IllegalStateException("Screen capture permission data is missing.")

    startForeground(NOTIFICATION_ID, createNotification())
    startError = null
    session = CaptureSessionFiles.create(this)
    captureMetrics = getCaptureMetrics()
    sessionStartedElapsedMs = SystemClock.elapsedRealtime()
    currentSegmentStartedOffsetMs = 0L
    pausedDurationMs = 0L
    pauseStartedElapsedMs = null
    isPaused = false
    startedAt = requireNotNull(session).startedAt
    lastRecordingPath = null

    val firstFile = CaptureSessionFiles.newSegmentFile(requireNotNull(session))
    val recorder = createRecorder(firstFile, requireNotNull(captureMetrics))
    mediaRecorder = recorder
    session?.currentSegmentPath = firstFile.absolutePath
    CaptureSessionFiles.save(requireNotNull(session))

    val projectionManager =
      getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
    mediaProjection = requireNotNull(projectionManager.getMediaProjection(resultCode, resultData)) {
      "Android did not create the screen capture session."
    }.apply {
      registerCallback(projectionCallback, mainHandler)
    }

    activeRecordingPath = firstFile.absolutePath
    virtualDisplay = requireNotNull(mediaProjection?.createVirtualDisplay(
      "QACaptureRollingRecording",
      captureMetrics!!.width,
      captureMetrics!!.height,
      captureMetrics!!.densityDpi,
      DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
      recorder.surface,
      null,
      mainHandler
    )) { "Android could not create the screen capture display." }

    recorder.start()
    currentSegmentStartedOffsetMs = 0L
    isRecording = true
    session?.let { CaptureSessionFiles.save(it) }
    showFloatingControls()
    scheduleSegmentRotation()
  }

  private fun rotateSegment() {
    if (!isRecording) return

    val activeSession = session ?: return
    val metrics = captureMetrics ?: return
    val nextFile = CaptureSessionFiles.newSegmentFile(activeSession)
    var nextRecorder: MediaRecorder? = null

    try {
      nextRecorder = createRecorder(nextFile, metrics)
      nextRecorder.start()
      checkNotNull(virtualDisplay) { "The screen capture display is no longer available." }
        .setSurface(nextRecorder.surface)
    } catch (error: Throwable) {
      runCatching { nextRecorder?.stop() }
      runCatching { nextRecorder?.release() }
      nextFile.delete()
      // Keep the current recorder attached and retry shortly. A transient rotation failure
      // should not end the user's screen capture session.
      mainHandler.postDelayed(segmentRotation, ROTATION_RETRY_MS)
      return
    }

    val boundaryOffsetMs = captureElapsedMs()
    val previousRecorder = mediaRecorder
    val previousPath = activeRecordingPath
    val previousStartOffsetMs = currentSegmentStartedOffsetMs

    mediaRecorder = nextRecorder
    activeRecordingPath = nextFile.absolutePath
    currentSegmentStartedOffsetMs = boundaryOffsetMs
    activeSession.currentSegmentPath = nextFile.absolutePath

    if (previousRecorder != null && previousPath != null) {
      completeSegment(previousRecorder, previousPath, previousStartOffsetMs, boundaryOffsetMs)
    }
    runCatching { persistAndPrune(activeSession, boundaryOffsetMs) }
    scheduleSegmentRotation()
  }

  private fun finishCapture(
    stopProjection: Boolean,
    onComplete: (CaptureSessionSnapshot?, Throwable?) -> Unit
  ) {
    if (!isRecording) {
      onComplete(null, IllegalStateException("There is no active screen capture session."))
      return
    }

    isRecording = false
    isFinalizing = true
    mainHandler.removeCallbacks(segmentRotation)
    floatingControls?.dismiss()
    floatingControls = null
    val activeSession = session
    activeSession?.status = "finalizing"
    finishCurrentSegment(detachSurface = true)
    isPaused = false
    pauseStartedElapsedMs = null
    releaseProjection(stopProjection)
    activeSession?.let { runCatching { CaptureSessionFiles.save(it) } }

    ioExecutor.execute {
      var failure: Throwable? = null
      var snapshot: CaptureSessionSnapshot? = null
      try {
        val completedSession = requireNotNull(activeSession) { "The capture session was lost." }
        completedSession.clips.clear()
        completedSession.clips.addAll(CaptureSessionFiles.buildIssueClips(completedSession))
        CaptureSessionFiles.removeTemporarySegments(completedSession)
        completedSession.status = "completed"
        CaptureSessionFiles.save(completedSession)
        lastRecordingPath = completedSession.clips.lastOrNull()?.recordingPath
        snapshot = completedSession.toSnapshot(isRecording = false)
      } catch (error: Throwable) {
        failure = error
        activeSession?.let {
          it.status = "interrupted"
          runCatching { CaptureSessionFiles.save(it) }
        }
      } finally {
        isFinalizing = false
        mainHandler.post {
          stopSelf()
          onComplete(snapshot, failure)
        }
      }
    }
  }

  private fun finishCurrentSegment(detachSurface: Boolean) {
    if (detachSurface) runCatching { virtualDisplay?.setSurface(null) }
    val recorder = mediaRecorder
    val path = activeRecordingPath
    val startedOffsetMs = currentSegmentStartedOffsetMs
    mediaRecorder = null
    activeRecordingPath = null

    if (recorder != null && path != null) {
      completeSegment(recorder, path, startedOffsetMs, captureElapsedMs())
    }
    runCatching { virtualDisplay?.release() }
    virtualDisplay = null
  }

  private fun completeSegment(
    recorder: MediaRecorder,
    path: String,
    startOffsetMs: Long,
    endOffsetMs: Long
  ) {
    val finalized = runCatching { recorder.stop() }.isSuccess
    runCatching { recorder.reset() }
    runCatching { recorder.release() }

    val segmentFile = File(path)
    val activeSession = session
    if (!finalized || !segmentFile.isFile || segmentFile.length() == 0L || activeSession == null) {
      segmentFile.delete()
      if (activeSession?.currentSegmentPath == path) activeSession.currentSegmentPath = null
      return
    }

    activeSession.segments.add(
      CaptureSegment(path, startOffsetMs, endOffsetMs.coerceAtLeast(startOffsetMs))
    )
    if (activeSession.currentSegmentPath == path) activeSession.currentSegmentPath = null
  }

  private fun persistAndPrune(activeSession: CaptureSession, activeOffsetMs: Long) {
    val cutoffMs = (activeOffsetMs - CaptureSessionFiles.ROLLING_BUFFER_MS).coerceAtLeast(0L)
    val expired = activeSession.segments.filter { segment ->
      segment.endOffsetMs < cutoffMs && !isPinned(segment, activeSession.markers)
    }
    expired.forEach { File(it.path).delete() }
    activeSession.segments.removeAll(expired.toSet())
    CaptureSessionFiles.save(activeSession)
  }

  private fun isPinned(segment: CaptureSegment, markers: List<CaptureMarker>): Boolean =
    markers.any { marker ->
      val rangeStart = (marker.offsetMs - CaptureSessionFiles.ISSUE_BEFORE_MS).coerceAtLeast(0L)
      val rangeEnd = marker.offsetMs + CaptureSessionFiles.ISSUE_AFTER_MS
      segment.endOffsetMs >= rangeStart && segment.startOffsetMs <= rangeEnd
    }

  private fun captureElapsedMs(): Long {
    val endElapsedMs = pauseStartedElapsedMs ?: SystemClock.elapsedRealtime()
    return (endElapsedMs - sessionStartedElapsedMs - pausedDurationMs).coerceAtLeast(0L)
  }

  private fun scheduleSegmentRotation() {
    val remainingMs = (currentSegmentStartedOffsetMs + SEGMENT_DURATION_MS - captureElapsedMs())
      .coerceAtLeast(0L)
    mainHandler.postDelayed(segmentRotation, remainingMs)
  }

  private fun showFloatingControls() {
    if (!Settings.canDrawOverlays(this)) {
      Log.w(TAG, "cannot show floating controls: overlay permission is not granted")
      return
    }
    floatingControls?.let { existing ->
      if (runCatching { existing.show(isPaused) }
          .onFailure { Log.e(TAG, "failed to update existing floating controls", it) }
          .isSuccess) return
      existing.dismiss()
      floatingControls = null
    }

    val overlay = CaptureFloatingControls(
      this,
      onMarkIssue = ::markIssueFromOverlay,
      onTogglePause = ::togglePauseCapture,
      onStop = ::stopFromOverlay
    )
    runCatching { overlay.show(isPaused) }
      .onSuccess { floatingControls = overlay }
      .onFailure { error ->
        Log.e(TAG, "failed to attach floating controls to WindowManager", error)
        overlay.dismiss()
        Toast.makeText(this, "Floating controls could not be shown.", Toast.LENGTH_SHORT).show()
      }
  }

  private fun markIssueFromOverlay() {
    markIssue { _, error ->
      mainHandler.post {
        val message = if (error == null) "Issue marked." else "Could not mark this issue."
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
      }
    }
  }

  private fun togglePauseCapture() {
    if (!isRecording || isFinalizing) return
    val recorder = mediaRecorder ?: return

    try {
      if (isPaused) {
        recorder.resume()
        val resumedAtElapsedMs = SystemClock.elapsedRealtime()
        pausedDurationMs += (
          resumedAtElapsedMs - (pauseStartedElapsedMs ?: resumedAtElapsedMs)
        ).coerceAtLeast(0L)
        pauseStartedElapsedMs = null
        isPaused = false
        floatingControls?.updatePaused(false)
        scheduleSegmentRotation()
      } else {
        recorder.pause()
        pauseStartedElapsedMs = SystemClock.elapsedRealtime()
        isPaused = true
        mainHandler.removeCallbacks(segmentRotation)
        floatingControls?.updatePaused(true)
      }
      runCatching { updateNotification() }
    } catch (_: Throwable) {
      if (!isPaused) {
        mainHandler.removeCallbacks(segmentRotation)
        scheduleSegmentRotation()
      }
      Toast.makeText(this, "Could not ${if (isPaused) "pause" else "resume"} recording.", Toast.LENGTH_SHORT).show()
    }
  }

  private fun stopFromOverlay() {
    Toast.makeText(this, "Finishing capture…", Toast.LENGTH_SHORT).show()
    finishCapture(stopProjection = true) { _, error ->
      if (error != null) {
        mainHandler.post {
          Toast.makeText(this, "Could not finish the recording.", Toast.LENGTH_LONG).show()
        }
      }
    }
  }

  private fun updateNotification() {
    val notificationManager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
    notificationManager.notify(NOTIFICATION_ID, createNotification())
  }

  private fun releaseProjection(stopProjection: Boolean) {
    val projection = mediaProjection
    mediaProjection = null
    runCatching { projection?.unregisterCallback(projectionCallback) }
    if (stopProjection) runCatching { projection?.stop() }
  }

  private fun failToStart(error: Throwable) {
    startError = error.message ?: "The screen recorder could not start."
    isRecording = false
    isFinalizing = false
    isPaused = false
    pausedDurationMs = 0L
    pauseStartedElapsedMs = null
    mainHandler.removeCallbacks(segmentRotation)
    runCatching { virtualDisplay?.release() }
    virtualDisplay = null
    runCatching { mediaRecorder?.release() }
    mediaRecorder = null
    releaseProjection(stopProjection = true)
    session?.let {
      it.currentSegmentPath?.let { path -> File(path).delete() }
      it.directory.deleteRecursively()
    }
    session = null
    activeRecordingPath = null
    startedAt = null
    stopSelf()
  }

  private fun createRecorder(outputFile: File, metrics: CaptureMetrics): MediaRecorder {
    val recorder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
      MediaRecorder(this)
    } else {
      @Suppress("DEPRECATION")
      MediaRecorder()
    }

    try {
      recorder.setVideoSource(MediaRecorder.VideoSource.SURFACE)
      recorder.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
      recorder.setOutputFile(outputFile.absolutePath)
      recorder.setVideoEncoder(MediaRecorder.VideoEncoder.H264)
      recorder.setVideoEncodingBitRate(VIDEO_BIT_RATE)
      recorder.setVideoFrameRate(VIDEO_FRAME_RATE)
      recorder.setVideoSize(metrics.width, metrics.height)
      recorder.prepare()
      return recorder
    } catch (error: Throwable) {
      runCatching { recorder.release() }
      outputFile.delete()
      throw error
    }
  }

  private fun getCaptureMetrics(): CaptureMetrics {
    val displayMetrics = DisplayMetrics()
    val windowManager = getSystemService(Context.WINDOW_SERVICE) as WindowManager

    @Suppress("DEPRECATION")
    windowManager.defaultDisplay.getRealMetrics(displayMetrics)

    val sourceWidth = displayMetrics.widthPixels
    val sourceHeight = displayMetrics.heightPixels
    val maxDimension = 1280f
    val scale = minOf(1f, maxDimension / maxOf(sourceWidth, sourceHeight).toFloat())

    val width = ((sourceWidth * scale).roundToInt() / 2) * 2
    val height = ((sourceHeight * scale).roundToInt() / 2) * 2

    return CaptureMetrics(
      width = width.coerceAtLeast(2),
      height = height.coerceAtLeast(2),
      densityDpi = displayMetrics.densityDpi
    )
  }

  private fun createNotification(): Notification {
    val notificationManager =
      getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
      val channel = NotificationChannel(
        NOTIFICATION_CHANNEL_ID,
        "QA Capture recording",
        NotificationManager.IMPORTANCE_LOW
      )
      notificationManager.createNotificationChannel(channel)
    }

    return Notification.Builder(this, NOTIFICATION_CHANNEL_ID)
      .setContentTitle(if (isPaused) "QA Capture is paused" else "QA Capture is recording")
      .setContentText(if (isPaused) "Resume from the floating controls." else "Keeps a rolling 2-minute buffer and saves issue markers.")
      .setSmallIcon(android.R.drawable.presence_video_online)
      .setOngoing(true)
      .build()
  }

  private data class CaptureMetrics(
    val width: Int,
    val height: Int,
    val densityDpi: Int
  )

  private fun CaptureSession.toSnapshot(isRecording: Boolean, recovered: Boolean = false) =
    CaptureSessionSnapshot(
      isRecording = isRecording,
      isPaused = isRecording && this@CaptureRecordingService.isPaused,
      elapsedMs = if (isRecording) captureElapsedMs() else 0L,
      startedAt = startedAt,
      markers = markers.toList(),
      clips = clips.toList(),
      recovered = recovered
    )

  companion object {
    const val ACTION_START = "com.samuelo.qacapture.capture.START"
    const val ACTION_STOP = "com.samuelo.qacapture.capture.STOP"
    const val EXTRA_RESULT_CODE = "resultCode"
    const val EXTRA_RESULT_DATA = "resultData"

    private const val NOTIFICATION_ID = 7341
    private const val NOTIFICATION_CHANNEL_ID = "qa_capture_recording"
    private const val TAG = "QACaptureRecorder"
    private const val VIDEO_BIT_RATE = 6_000_000
    private const val VIDEO_FRAME_RATE = 30
    private const val SEGMENT_DURATION_MS = 10_000L
    private const val ROTATION_RETRY_MS = 2_000L

    private val ioExecutor = Executors.newSingleThreadExecutor()
    private val mainHandler = Handler(Looper.getMainLooper())

    @Volatile
    var isRecording: Boolean = false

    @Volatile
    var isFinalizing: Boolean = false

    @Volatile
    var isPaused: Boolean = false

    @Volatile
    var activeRecordingPath: String? = null

    @Volatile
    var lastRecordingPath: String? = null

    @Volatile
    var startedAt: Long? = null

    @Volatile
    var startError: String? = null

    @Volatile
    private var serviceInstance: CaptureRecordingService? = null

    internal fun currentElapsedMs(): Long = serviceInstance?.captureElapsedMs() ?: 0L

    internal fun markIssue(onComplete: (CaptureMarker?, Throwable?) -> Unit) {
      val service = serviceInstance
      if (service == null) {
        onComplete(null, IllegalStateException("There is no active screen capture session."))
        return
      }
      service.mainHandler.post {
        val activeSession = service.session
        if (!isRecording || isPaused || activeSession == null) {
          onComplete(null, IllegalStateException("Resume recording before marking an issue."))
          return@post
        }
        val offsetMs = service.captureElapsedMs()
        val marker = CaptureMarker(UUID.randomUUID().toString(), System.currentTimeMillis(), offsetMs)
        activeSession.markers.add(marker)
        runCatching { CaptureSessionFiles.save(activeSession) }
          .onSuccess { onComplete(marker, null) }
          .onFailure { onComplete(null, it) }
      }
    }

    internal fun togglePause(onComplete: (Boolean) -> Unit) {
      val service = serviceInstance
      if (service == null) {
        onComplete(false)
        return
      }
      service.mainHandler.post {
        service.togglePauseCapture()
        onComplete(isPaused)
      }
    }

    internal fun ensureFloatingControls() {
      serviceInstance?.let { service ->
        service.mainHandler.post { service.showFloatingControls() }
      }
    }

    internal fun stopAndFinalize(onComplete: (CaptureSessionSnapshot?, Throwable?) -> Unit) {
      val service = serviceInstance
      if (service == null) {
        onComplete(null, IllegalStateException("The screen capture service is unavailable."))
        return
      }
      service.mainHandler.post {
        service.finishCapture(stopProjection = true, onComplete = onComplete)
      }
    }

    internal fun restoreLatest(context: Context, onComplete: (CaptureSessionSnapshot?, Throwable?) -> Unit) {
      if (isRecording) {
        ioExecutor.execute {
          val snapshot = CaptureSessionFiles.loadLatest(context)?.toSnapshot(isRecording = true)
          mainHandler.post { onComplete(snapshot, null) }
        }
        return
      }

      ioExecutor.execute {
        var failure: Throwable? = null
        var snapshot: CaptureSessionSnapshot? = null
        try {
          val latest = CaptureSessionFiles.loadLatest(context)
          if (latest != null) {
            val wasInterrupted = latest.status == "recording" || latest.status == "finalizing" || latest.status == "interrupted"
            if (wasInterrupted) {
              latest.currentSegmentPath?.let { File(it).delete() }
              latest.currentSegmentPath = null
              latest.status = "interrupted"
              latest.clips.clear()
              CaptureSessionFiles.save(latest)
              latest.clips.addAll(CaptureSessionFiles.buildIssueClips(latest))
              CaptureSessionFiles.removeTemporarySegments(latest)
              latest.status = "recovered"
              CaptureSessionFiles.save(latest)
            }
            snapshot = latest.toSnapshot(isRecording = false, recovered = wasInterrupted)
          }
        } catch (error: Throwable) {
          failure = error
        }
        mainHandler.post { onComplete(snapshot, failure) }
      }
    }

    private fun CaptureSession.toSnapshot(isRecording: Boolean, recovered: Boolean = false) =
      CaptureSessionSnapshot(
        isRecording = isRecording,
        isPaused = isRecording && CaptureRecordingService.isPaused,
        elapsedMs = if (isRecording) CaptureRecordingService.currentElapsedMs() else 0L,
        startedAt = startedAt,
        markers = markers.toList(),
        clips = clips.toList(),
        recovered = recovered
      )
  }
}
