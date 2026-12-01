package com.samuelo.qacapture.capture

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.provider.MediaStore
import android.util.Log
import expo.modules.kotlin.Promise
import expo.modules.kotlin.activityresult.AppContextActivityResultContract
import expo.modules.kotlin.activityresult.AppContextActivityResultLauncher
import expo.modules.kotlin.exception.Exceptions
import expo.modules.kotlin.modules.Module
import expo.modules.kotlin.modules.ModuleDefinition
import java.io.File
import java.io.FileInputStream

class CaptureRecorderModule : Module() {
  private val logTag = "QACaptureRecorder"

  private val context: Context
    get() = appContext.reactContext ?: throw Exceptions.ReactContextLost()

  private lateinit var screenCaptureLauncher:
    AppContextActivityResultLauncher<Boolean, MediaProjectionResult>
  private lateinit var overlayPermissionLauncher:
    AppContextActivityResultLauncher<Boolean, Unit>
  private var pendingStartPromise: Promise? = null
  private val mainHandler = Handler(Looper.getMainLooper())

  override fun definition() = ModuleDefinition {
    Name("QACaptureRecorder")

    RegisterActivityContracts {
      screenCaptureLauncher = registerForActivityResult(
        MediaProjectionPermissionContract()
      )
      overlayPermissionLauncher = registerForActivityResult(
        OverlayPermissionContract()
      )
    }

    AsyncFunction("startCapture") { promise: Promise ->
      if (CaptureRecordingService.isRecording) {
        promise.resolve(statusMap())
        return@AsyncFunction
      }

      if (CaptureRecordingService.isFinalizing) {
        promise.reject("CAPTURE_FINALIZING", "Wait for the current capture to finish preparing previews.", null)
        return@AsyncFunction
      }

      if (pendingStartPromise != null) {
        promise.reject("CAPTURE_PENDING", "A screen capture permission request is already active.", null)
        return@AsyncFunction
      }

      pendingStartPromise = promise
      screenCaptureLauncher.launch(true) { result ->
        pendingStartPromise = null
        val resultData = result.data
        if (result.resultCode != android.app.Activity.RESULT_OK || resultData == null) {
          promise.reject("CAPTURE_CANCELLED", "Screen capture permission was cancelled.", null)
          return@launch
        }

        try {
          CaptureRecordingService.startError = null
          val serviceIntent = Intent(context, CaptureRecordingService::class.java).apply {
            action = CaptureRecordingService.ACTION_START
            putExtra(CaptureRecordingService.EXTRA_RESULT_CODE, result.resultCode)
            putExtra(CaptureRecordingService.EXTRA_RESULT_DATA, resultData)
          }

          if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.startForegroundService(serviceIntent)
          } else {
            context.startService(serviceIntent)
          }

          waitForRecorderStart(promise)
        } catch (error: Throwable) {
          promise.reject("CAPTURE_START_FAILED", error.message, error)
        }
      }
    }

    AsyncFunction("stopCapture") { promise: Promise ->
      CaptureRecordingService.stopAndFinalize { snapshot, error ->
        if (error != null) {
          promise.reject("CAPTURE_STOP_FAILED", error.message, error)
        } else if (snapshot != null) {
          promise.resolve(snapshotMap(snapshot))
        } else {
          promise.reject("CAPTURE_STOP_FAILED", "The capture could not be finalized.", null)
        }
      }
    }

    AsyncFunction("requestOverlayPermission") { promise: Promise ->
      try {
        Log.i(logTag, "requestOverlayPermission entered")
        val alreadyGranted = Settings.canDrawOverlays(context)
        Log.i(logTag, "overlay permission before settings=$alreadyGranted")
        if (alreadyGranted) {
          CaptureRecordingService.ensureFloatingControls()
          promise.resolve(true)
          return@AsyncFunction
        }

        Log.i(logTag, "launching Android overlay permission settings")
        overlayPermissionLauncher.launch(true) {
          try {
            val isGranted = Settings.canDrawOverlays(context)
            Log.i(logTag, "overlay permission settings returned; granted=$isGranted")
            if (isGranted) CaptureRecordingService.ensureFloatingControls()
            promise.resolve(isGranted)
          } catch (error: Throwable) {
            Log.e(logTag, "failed to process overlay permission result", error)
            promise.reject("OVERLAY_RESULT_FAILED", error.message, error)
          }
        }
      } catch (error: Throwable) {
        Log.e(logTag, "failed to launch overlay permission settings", error)
        promise.reject("OVERLAY_SETTINGS_FAILED", error.message, error)
      }
    }

    AsyncFunction("togglePause") { promise: Promise ->
      CaptureRecordingService.togglePause { isPaused -> promise.resolve(isPaused) }
    }

    Function("getStatus") {
      statusMap()
    }

    AsyncFunction("markIssue") { promise: Promise ->
      CaptureRecordingService.markIssue { marker, error ->
        if (error != null) {
          promise.reject("CAPTURE_MARKER_FAILED", error.message, error)
        } else if (marker != null) {
          promise.resolve(markerMap(marker))
        } else {
          promise.reject("CAPTURE_MARKER_FAILED", "Could not save the issue marker.", null)
        }
      }
    }

    AsyncFunction("restoreCapture") { promise: Promise ->
      CaptureRecordingService.restoreLatest(context) { snapshot, error ->
        if (error != null) {
          promise.reject("CAPTURE_RESTORE_FAILED", error.message, error)
        } else {
          promise.resolve(snapshot?.let(::snapshotMap) ?: emptyMap<String, Any>())
        }
      }
    }

    AsyncFunction("saveRecording") { recordingPath: String ->
      mapOf("recordingUri" to exportRecording(recordingPath).toString())
    }

    AsyncFunction("openRecording") { recordingPath: String ->
      val recordingUri = exportRecording(recordingPath)
      val viewIntent = Intent(Intent.ACTION_VIEW).apply {
        setDataAndType(recordingUri, "video/mp4")
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
      }
      context.startActivity(viewIntent)
      mapOf("recordingUri" to recordingUri.toString())
    }
  }

  private fun waitForRecorderStart(promise: Promise, attempt: Int = 0) {
    mainHandler.postDelayed({
      if (CaptureRecordingService.isRecording) {
        promise.resolve(statusMap())
      } else if (CaptureRecordingService.startError != null) {
        promise.reject("CAPTURE_START_FAILED", CaptureRecordingService.startError, null)
      } else if (attempt >= 50) {
        promise.reject("CAPTURE_START_TIMEOUT", "The screen recorder did not start.", null)
      } else {
        waitForRecorderStart(promise, attempt + 1)
      }
    }, 100)
  }

  private fun statusMap() = buildMap<String, Any> {
    put("isRecording", CaptureRecordingService.isRecording)
    put("isPaused", CaptureRecordingService.isPaused)
    put("isFinalizing", CaptureRecordingService.isFinalizing)
    put("elapsedMs", CaptureRecordingService.currentElapsedMs())
    put("overlayPermission", Settings.canDrawOverlays(context))
    CaptureRecordingService.startedAt?.let { put("startedAt", it) }
    CaptureRecordingService.activeRecordingPath?.let { put("recordingPath", it) }
  }

  private fun snapshotMap(snapshot: CaptureSessionSnapshot) = buildMap<String, Any> {
    put("isRecording", snapshot.isRecording)
    put("isPaused", snapshot.isPaused)
    put("elapsedMs", snapshot.elapsedMs)
    put("markers", snapshot.markers.map(::markerMap))
    put("clips", snapshot.clips.map(::clipMap))
    put("recovered", snapshot.recovered)
    snapshot.startedAt?.let { put("startedAt", it) }
  }

  private fun markerMap(marker: CaptureMarker) = mapOf(
    "id" to marker.id,
    "capturedAt" to marker.capturedAt,
    "offsetMs" to marker.offsetMs
  )

  private fun clipMap(clip: CaptureIssueClip) = buildMap<String, Any> {
    put("id", clip.id)
    put("recordingPath", clip.recordingPath)
    put("startOffsetMs", clip.startOffsetMs)
    put("durationMs", clip.durationMs)
    clip.markerId?.let { put("markerId", it) }
    clip.markerOffsetMs?.let { put("markerOffsetMs", it) }
    clip.partIndex?.let { put("partIndex", it) }
    clip.partCount?.let { put("partCount", it) }
  }

  private fun exportRecording(recordingPath: String): Uri {
    val sourceFile = File(recordingPath)
    require(sourceFile.exists()) { "Recording file does not exist: $recordingPath" }

    val resolver = context.contentResolver
    val values = ContentValues().apply {
      put(MediaStore.Video.Media.DISPLAY_NAME, "qa-capture-${System.currentTimeMillis()}.mp4")
      put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        put(MediaStore.Video.Media.RELATIVE_PATH, "${Environment.DIRECTORY_MOVIES}/QA Capture")
        put(MediaStore.Video.Media.IS_PENDING, 1)
      }
    }

    val collection = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
      MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
    } else {
      MediaStore.Video.Media.EXTERNAL_CONTENT_URI
    }
    val recordingUri = requireNotNull(resolver.insert(collection, values)) {
      "Could not create a media library entry for the recording."
    }

    try {
      val outputStream = requireNotNull(resolver.openOutputStream(recordingUri)) {
        "Could not open the exported recording for writing."
      }
      outputStream.use { output ->
        FileInputStream(sourceFile).use { input -> input.copyTo(output) }
      }

      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        val completedValues = ContentValues().apply {
          put(MediaStore.Video.Media.IS_PENDING, 0)
        }
        resolver.update(recordingUri, completedValues, null, null)
      }
    } catch (error: Throwable) {
      resolver.delete(recordingUri, null, null)
      throw error
    }

    return recordingUri
  }

  private class MediaProjectionPermissionContract :
    AppContextActivityResultContract<Boolean, MediaProjectionResult> {
    override fun createIntent(context: Context, input: Boolean): Intent {
      val manager = context.getSystemService(Context.MEDIA_PROJECTION_SERVICE)
        as MediaProjectionManager
      return manager.createScreenCaptureIntent()
    }

    override fun parseResult(
      input: Boolean,
      resultCode: Int,
      intent: Intent?
    ) = MediaProjectionResult(resultCode, intent)
  }

  private class OverlayPermissionContract : AppContextActivityResultContract<Boolean, Unit> {
    override fun createIntent(context: Context, input: Boolean): Intent {
      val intent = Intent(
        Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
        Uri.parse("package:${context.packageName}")
      )
      Log.i("QACaptureRecorder", "created overlay settings intent for ${context.packageName}")
      return intent
    }

    override fun parseResult(input: Boolean, resultCode: Int, intent: Intent?): Unit {
      Log.i("QACaptureRecorder", "overlay settings activity returned; resultCode=$resultCode")
    }
  }

  private data class MediaProjectionResult(val resultCode: Int, val data: Intent?)
}
