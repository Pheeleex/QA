package com.samuelo.qacapture.capture

import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.util.UUID
import org.json.JSONArray
import org.json.JSONObject

internal data class CaptureMarker(
  val id: String,
  val capturedAt: Long,
  val offsetMs: Long
)

internal data class CaptureSegment(
  val path: String,
  val startOffsetMs: Long,
  val endOffsetMs: Long
)

internal data class CaptureIssueClip(
  val id: String,
  val recordingPath: String,
  val startOffsetMs: Long,
  val durationMs: Long,
  val markerId: String? = null,
  val markerOffsetMs: Long? = null,
  val partIndex: Int? = null,
  val partCount: Int? = null
)

internal data class CaptureSession(
  val id: String,
  val directory: File,
  val startedAt: Long,
  var status: String,
  val markers: MutableList<CaptureMarker> = mutableListOf(),
  val segments: MutableList<CaptureSegment> = mutableListOf(),
  val clips: MutableList<CaptureIssueClip> = mutableListOf(),
  var currentSegmentPath: String? = null
)

internal object CaptureSessionFiles {
  const val ROLLING_BUFFER_MS = 120_000L
  const val ISSUE_BEFORE_MS = 30_000L
  const val ISSUE_AFTER_MS = 10_000L
  private const val ROOT_DIRECTORY = "qa-capture/sessions"

  fun create(context: Context): CaptureSession {
    val root = File(context.filesDir, ROOT_DIRECTORY)
    root.mkdirs()

    val id = UUID.randomUUID().toString()
    val directory = File(root, "session-$id")
    File(directory, "segments").mkdirs()
    File(directory, "clips").mkdirs()

    return CaptureSession(
      id = id,
      directory = directory,
      startedAt = System.currentTimeMillis(),
      status = "recording"
    ).also(::save)
  }

  fun newSegmentFile(session: CaptureSession): File {
    val directory = File(session.directory, "segments")
    directory.mkdirs()
    return File(directory, "segment-${UUID.randomUUID()}.mp4")
  }

  fun save(session: CaptureSession) {
    val manifest = File(session.directory, "session.json")
    val temporary = File(session.directory, "session.json.tmp")
    val json = JSONObject().apply {
      put("id", session.id)
      put("startedAt", session.startedAt)
      put("status", session.status)
      put("currentSegmentPath", session.currentSegmentPath ?: JSONObject.NULL)
      put("markers", JSONArray().apply {
        session.markers.forEach { marker ->
          put(JSONObject().apply {
            put("id", marker.id)
            put("capturedAt", marker.capturedAt)
            put("offsetMs", marker.offsetMs)
          })
        }
      })
      put("segments", JSONArray().apply {
        session.segments.forEach { segment ->
          put(JSONObject().apply {
            put("path", segment.path)
            put("startOffsetMs", segment.startOffsetMs)
            put("endOffsetMs", segment.endOffsetMs)
          })
        }
      })
      put("clips", JSONArray().apply {
        session.clips.forEach { clip ->
          put(JSONObject().apply {
            put("id", clip.id)
            put("recordingPath", clip.recordingPath)
            put("startOffsetMs", clip.startOffsetMs)
            put("durationMs", clip.durationMs)
            put("markerId", clip.markerId ?: JSONObject.NULL)
            put("markerOffsetMs", clip.markerOffsetMs ?: JSONObject.NULL)
            put("partIndex", clip.partIndex ?: JSONObject.NULL)
            put("partCount", clip.partCount ?: JSONObject.NULL)
          })
        }
      })
    }

    FileOutputStream(temporary).use { stream ->
      stream.write(json.toString().toByteArray(Charsets.UTF_8))
      stream.fd.sync()
    }
    if (!temporary.renameTo(manifest)) {
      manifest.delete()
      check(temporary.renameTo(manifest)) { "Could not save the capture session manifest." }
    }
  }

  fun loadLatest(context: Context): CaptureSession? {
    val root = File(context.filesDir, ROOT_DIRECTORY)
    val directory = root.listFiles()
      ?.filter { it.isDirectory && File(it, "session.json").isFile }
      ?.maxByOrNull { File(it, "session.json").lastModified() }
      ?: return null
    val json = runCatching { JSONObject(File(directory, "session.json").readText()) }
      .getOrNull() ?: return null

    val session = CaptureSession(
      id = json.optString("id", directory.name.removePrefix("session-")),
      directory = directory,
      startedAt = json.optLong("startedAt"),
      status = json.optString("status", "interrupted"),
      currentSegmentPath = if (json.has("currentSegmentPath") && !json.isNull("currentSegmentPath")) {
        json.optString("currentSegmentPath").takeIf { it.isNotBlank() }
      } else null
    )

    json.optJSONArray("markers")?.let { markers ->
      for (index in 0 until markers.length()) {
        val marker = markers.optJSONObject(index) ?: continue
        session.markers.add(
          CaptureMarker(
            id = marker.optString("id"),
            capturedAt = marker.optLong("capturedAt"),
            offsetMs = marker.optLong("offsetMs")
          )
        )
      }
    }
    json.optJSONArray("segments")?.let { segments ->
      for (index in 0 until segments.length()) {
        val segment = segments.optJSONObject(index) ?: continue
        session.segments.add(
          CaptureSegment(
            path = segment.optString("path"),
            startOffsetMs = segment.optLong("startOffsetMs"),
            endOffsetMs = segment.optLong("endOffsetMs")
          )
        )
      }
    }
    json.optJSONArray("clips")?.let { clips ->
      for (index in 0 until clips.length()) {
        val clip = clips.optJSONObject(index) ?: continue
        session.clips.add(
          CaptureIssueClip(
            id = clip.optString("id"),
            recordingPath = clip.optString("recordingPath"),
            startOffsetMs = clip.optLong("startOffsetMs"),
            durationMs = clip.optLong("durationMs"),
            markerId = if (clip.has("markerId") && !clip.isNull("markerId")) {
              clip.optString("markerId").takeIf { it.isNotBlank() }
            } else null,
            markerOffsetMs = if (clip.has("markerOffsetMs") && !clip.isNull("markerOffsetMs")) {
              clip.optLong("markerOffsetMs")
            } else null,
            partIndex = if (clip.has("partIndex") && !clip.isNull("partIndex")) {
              clip.optInt("partIndex")
            } else null,
            partCount = if (clip.has("partCount") && !clip.isNull("partCount")) {
              clip.optInt("partCount")
            } else null
          )
        )
      }
    }
    return session
  }

  fun buildIssueClips(session: CaptureSession): List<CaptureIssueClip> {
    val existingSegments = session.segments
      .filter { File(it.path).isFile && File(it.path).length() > 0L }
      .sortedBy { it.startOffsetMs }
    if (existingSegments.isEmpty()) return emptyList()

    val selections = if (session.markers.isEmpty()) {
      val end = existingSegments.last().endOffsetMs
      val cutoff = (end - ROLLING_BUFFER_MS).coerceAtLeast(0L)
      listOf(null to existingSegments.filter { it.endOffsetMs >= cutoff })
    } else {
      session.markers.map { marker ->
        val rangeStart = (marker.offsetMs - ISSUE_BEFORE_MS).coerceAtLeast(0L)
        val rangeEnd = marker.offsetMs + ISSUE_AFTER_MS
        marker to existingSegments.filter { segment ->
          segment.endOffsetMs >= rangeStart && segment.startOffsetMs <= rangeEnd
        }
      }
    }

    val clips = mutableListOf<CaptureIssueClip>()
    selections.forEach { (marker, selectedSegments) ->
      if (selectedSegments.isEmpty()) return@forEach
      val startOffset = selectedSegments.first().startOffsetMs
      val endOffset = selectedSegments.last().endOffsetMs
      val clipId = marker?.id ?: "recent-${session.id}"
      val outputFile = File(File(session.directory, "clips"), "clip-$clipId.mp4")
      if (muxSegments(selectedSegments, outputFile, startOffset)) {
        clips.add(
          CaptureIssueClip(
            id = clipId,
            recordingPath = outputFile.absolutePath,
            startOffsetMs = startOffset,
            durationMs = (endOffset - startOffset).coerceAtLeast(0L),
            markerId = marker?.id,
            markerOffsetMs = marker?.let { (it.offsetMs - startOffset).coerceAtLeast(0L) }
          )
        )
      } else {
        outputFile.delete()
        selectedSegments.forEachIndexed { partIndex, segment ->
          if (!File(segment.path).isFile || File(segment.path).length() == 0L) return@forEachIndexed
          val segmentClipId = "$clipId-part-${partIndex + 1}"
          clips.add(
            CaptureIssueClip(
              id = segmentClipId,
              recordingPath = segment.path,
              startOffsetMs = segment.startOffsetMs,
              durationMs = (segment.endOffsetMs - segment.startOffsetMs).coerceAtLeast(0L),
              markerId = marker?.id,
              markerOffsetMs = marker?.let { issue ->
                (issue.offsetMs - segment.startOffsetMs).takeIf { offset ->
                  offset >= 0L && offset <= segment.endOffsetMs - segment.startOffsetMs
                }
              },
              partIndex = partIndex + 1,
              partCount = selectedSegments.size
            )
          )
        }
      }
    }
    return clips
  }

  fun removeTemporarySegments(session: CaptureSession) {
    val retainedPaths = session.clips.map { it.recordingPath }.toSet()
    session.segments.forEach { segment ->
      if (segment.path !in retainedPaths) File(segment.path).delete()
    }
    File(session.directory, "segments").listFiles()?.forEach { file ->
      if (file.absolutePath !in retainedPaths) file.delete()
    }
    session.segments.clear()
    session.currentSegmentPath = null
  }

  private fun muxSegments(
    segments: List<CaptureSegment>,
    outputFile: File,
    clipStartOffsetMs: Long
  ): Boolean {
    outputFile.parentFile?.mkdirs()
    outputFile.delete()
    var muxer: MediaMuxer? = null
    var muxerStarted = false
    var trackIndex = -1
    var lastPresentationTimeUs = -1L

    try {
      muxer = MediaMuxer(outputFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
      val bufferInfo = MediaCodec.BufferInfo()
      val buffer = ByteBuffer.allocate(4 * 1024 * 1024)

      segments.forEach { segment ->
        val extractor = MediaExtractor()
        try {
          extractor.setDataSource(segment.path)
          val videoTrackIndex = (0 until extractor.trackCount).firstOrNull { index ->
            extractor.getTrackFormat(index).getString(MediaFormat.KEY_MIME)?.startsWith("video/") == true
          } ?: return@forEach
          val format = extractor.getTrackFormat(videoTrackIndex)
          if (!muxerStarted) {
            trackIndex = muxer.addTrack(format)
            muxer.start()
            muxerStarted = true
          }
          extractor.selectTrack(videoTrackIndex)

          while (true) {
            buffer.clear()
            val sampleSize = extractor.readSampleData(buffer, 0)
            if (sampleSize < 0) break

            val segmentOffsetUs = (segment.startOffsetMs - clipStartOffsetMs) * 1_000L
            val sampleTimeUs = (segmentOffsetUs + extractor.sampleTime).coerceAtLeast(0L)
            val monotonicSampleTimeUs = if (sampleTimeUs <= lastPresentationTimeUs) {
              lastPresentationTimeUs + 1L
            } else sampleTimeUs
            bufferInfo.set(0, sampleSize, monotonicSampleTimeUs, extractor.sampleFlags)
            muxer.writeSampleData(trackIndex, buffer, bufferInfo)
            lastPresentationTimeUs = monotonicSampleTimeUs
            if (!extractor.advance()) break
          }
        } finally {
          extractor.release()
        }
      }

      if (!muxerStarted) return false
      muxer.stop()
      muxerStarted = false
      return outputFile.isFile && outputFile.length() > 0L
    } catch (_: Throwable) {
      outputFile.delete()
      return false
    } finally {
      if (muxerStarted) runCatching { muxer?.stop() }
      runCatching { muxer?.release() }
    }
  }
}
