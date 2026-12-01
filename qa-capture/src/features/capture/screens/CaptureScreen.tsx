import { useEffect, useRef, useState } from "react";
import { useVideoPlayer, VideoView } from "expo-video";
import {
  AppState,
  Alert,
  Platform,
  Pressable,
  ScrollView,
  StyleSheet,
  Text,
  View,
} from "react-native";

import {
  getCaptureStatus,
  markIssue,
  openRecording,
  requestOverlayPermission,
  restoreCapture,
  saveRecording,
  startCapture,
  stopCapture,
  togglePause,
} from "../services/captureRecorder";
import { useCaptureStore } from "../store/useCaptureStore";
import type { CaptureIssueClip } from "../types";

export function CaptureScreen() {
  const [busy, setBusy] = useState(false);
  const [restoring, setRestoring] = useState(true);
  const [overlayPermission, setOverlayPermission] = useState(false);
  const {
    isRecording,
    isPaused,
    isFinalizing,
    elapsedMs,
    markers,
    clips,
    recovered,
    startSession,
    stopSession,
    addMarker,
    restoreSession,
    updateRecorderStatus,
  } = useCaptureStore();
  const wasRecording = useRef(false);
  // Fast Refresh can preserve the pre-rolling Zustand state, which had no `clips` field.
  const clipList = clips ?? [];
  const markerList = markers ?? [];

  useEffect(() => {
    let mounted = true;
    let syncing = false;

    const synchronize = async (restoreClips: boolean) => {
      if (syncing) return;
      syncing = true;
      try {
        const status = await getCaptureStatus();
        if (!mounted) return;
        setOverlayPermission(status.overlayPermission);
        if (
          status.isRecording ||
          status.isFinalizing ||
          isRecording ||
          isFinalizing
        ) {
          wasRecording.current = true;
        }
        updateRecorderStatus({
          isRecording: status.isRecording,
          isPaused: status.isPaused,
          isFinalizing: status.isFinalizing,
          elapsedMs: status.elapsedMs,
        });

        const shouldRestore =
          restoreClips ||
          (!status.isRecording && !status.isFinalizing && wasRecording.current);
        if (shouldRestore && !status.isFinalizing) {
          restoreSession(await restoreCapture());
          wasRecording.current = status.isRecording;
        }
      } catch {
        // A temporary bridge error should not interrupt the active capture UI.
      } finally {
        syncing = false;
        if (mounted) setRestoring(false);
      }
    };

    void synchronize(true);
    const interval = setInterval(() => void synchronize(false), 1000);
    const appStateSubscription = AppState.addEventListener("change", (state) => {
      if (state === "active") void synchronize(true);
    });

    return () => {
      mounted = false;
      clearInterval(interval);
      appStateSubscription.remove();
    };
  }, [isFinalizing, isRecording, restoreSession, updateRecorderStatus]);

  const handleStart = async () => {
    if (Platform.OS !== "android") {
      Alert.alert("Android only", "Screen capture is currently available on Android.");
      return;
    }

    try {
      setBusy(true);
      const result = await startCapture();
      startSession({ startedAt: result.startedAt, elapsedMs: result.elapsedMs });
    } catch (error) {
      Alert.alert("Could not start capture", getErrorMessage(error));
    } finally {
      setBusy(false);
    }
  };

  const handleTogglePause = async () => {
    try {
      setBusy(true);
      const paused = await togglePause();
      updateRecorderStatus({
        isRecording: true,
        isPaused: paused,
        isFinalizing: false,
        elapsedMs,
      });
    } catch (error) {
      Alert.alert("Could not change recording", getErrorMessage(error));
    } finally {
      setBusy(false);
    }
  };

  const handleRequestOverlayPermission = async () => {
    console.log("[CaptureScreen] floating controls enable pressed", {
      platform: Platform.OS,
      busy,
    });
    try {
      setBusy(true);
      const granted = await requestOverlayPermission();
      console.log("[CaptureScreen] floating controls permission result", { granted });
      setOverlayPermission(granted);
      if (!granted) {
        Alert.alert(
          "Floating controls not enabled",
          "Allow QA Capture to display over other apps, then return here."
        );
      }
    } catch (error) {
      console.error("[CaptureScreen] floating controls permission failed", {
        error,
        stack: error instanceof Error ? error.stack : undefined,
      });
      Alert.alert("Could not open Android settings", getErrorMessage(error));
    } finally {
      setBusy(false);
    }
  };

  const handleStop = async () => {
    try {
      setBusy(true);
      const result = await stopCapture();
      stopSession(result.clips ?? [], result.markers ?? []);
    } catch (error) {
      let restored = false;
      try {
        restoreSession(await restoreCapture());
        restored = true;
      } catch {
        // Keep the original stop error visible if recovery also fails.
      }
      if (!restored) {
        try {
          const status = await getCaptureStatus();
          if (!status.isRecording && !status.isFinalizing) stopSession([], markerList);
        } catch {
          // The capture state will be restored when the screen is reopened.
        }
      }
      Alert.alert("Could not stop capture", getErrorMessage(error));
    } finally {
      setBusy(false);
    }
  };

  const handleMarkIssue = async () => {
    try {
      setBusy(true);
      addMarker(await markIssue());
    } catch (error) {
      Alert.alert("Could not mark issue", getErrorMessage(error));
    } finally {
      setBusy(false);
    }
  };

  const handleSaveRecording = async (recordingPath: string) => {
    try {
      setBusy(true);
      const result = await saveRecording(recordingPath);
      Alert.alert("Recording saved", result.recordingUri);
    } catch (error) {
      Alert.alert("Could not save recording", getErrorMessage(error));
    } finally {
      setBusy(false);
    }
  };

  const handleOpenRecording = async (recordingPath: string) => {
    try {
      setBusy(true);
      await openRecording(recordingPath);
    } catch (error) {
      Alert.alert("Could not open recording", getErrorMessage(error));
    } finally {
      setBusy(false);
    }
  };

  return (
    <ScrollView style={styles.container} contentContainerStyle={styles.content}>
      <View style={styles.statusPanel}>
        <Text style={styles.label}>Status</Text>
        <Text style={styles.statusText}>
          {isFinalizing
            ? "Finishing capture"
            : isRecording
              ? isPaused
                ? "Paused"
                : "Rolling capture"
              : "Idle"}
        </Text>
        <Text style={styles.metaText}>
          {isFinalizing
            ? "Preparing preview clips"
            : isRecording
              ? `${Math.floor(elapsedMs / 1000)}s active · keeps the last 2 minutes`
              : clipList.length > 0
                ? `${clipList.length} preview clip${clipList.length === 1 ? "" : "s"} ready`
                : "No capture clips yet"}
        </Text>
      </View>

      {Platform.OS === "android" && (
        <View style={styles.permissionPanel}>
          <View style={styles.permissionCopy}>
            <Text style={styles.permissionTitle}>Floating controls</Text>
            <Text style={styles.emptyText}>
              {overlayPermission
                ? "Enabled · drag the pill by REC while recording."
                : "Allow display over other apps to mark, pause, and stop while testing another screen."}
            </Text>
          </View>
          {!overlayPermission && (
            <Pressable
              disabled={busy}
              onPress={handleRequestOverlayPermission}
              style={({ pressed }) => [
                styles.permissionButton,
                (busy || pressed) && styles.buttonPressed,
              ]}
            >
              <Text style={styles.permissionButtonText}>Enable</Text>
            </Pressable>
          )}
        </View>
      )}

      <View style={styles.controls}>
        <Pressable
          disabled={busy || restoring || isRecording || isFinalizing}
          onPress={handleStart}
          style={({ pressed }) => [
            styles.button,
            styles.startButton,
            (busy || restoring || isRecording || isFinalizing || pressed) && styles.buttonPressed,
          ]}
        >
          <Text style={styles.buttonText}>Start</Text>
        </Pressable>

        <Pressable
          disabled={busy || !isRecording || isFinalizing}
          onPress={handleTogglePause}
          style={({ pressed }) => [
            styles.button,
            styles.pauseButton,
            isPaused && styles.resumeButton,
            (busy || !isRecording || isFinalizing || pressed) && styles.buttonPressed,
          ]}
        >
          <Text style={[styles.buttonText, !isPaused && styles.pauseButtonText]}>
            {isPaused ? "Resume" : "Pause"}
          </Text>
        </Pressable>

        <Pressable
          disabled={busy || !isRecording || isFinalizing}
          onPress={handleStop}
          style={({ pressed }) => [
            styles.button,
            styles.stopButton,
            (busy || !isRecording || isFinalizing || pressed) && styles.buttonPressed,
          ]}
        >
          <Text style={styles.buttonText}>Stop</Text>
        </Pressable>
      </View>

      <Pressable
        disabled={busy || restoring || !isRecording || isPaused || isFinalizing}
        onPress={handleMarkIssue}
        style={({ pressed }) => [
          styles.markerButton,
          (busy || restoring || !isRecording || isPaused || isFinalizing || pressed) && styles.markerButtonPressed,
        ]}
      >
        <Text style={styles.markerButtonText}>Save issue moment</Text>
      </Pressable>

      {recovered && !isRecording && (
        <Text style={styles.recoveryNote}>
          Recovered the last capture after an interruption. Only completed video segments are available.
        </Text>
      )}

      <View style={styles.clipPanel}>
        <Text style={styles.sectionTitle}>Preview clips</Text>
        {clipList.length === 0 ? (
          <Text style={styles.emptyText}>
            Stop capture to preview the recent buffer, or save an issue moment to keep its context.
          </Text>
        ) : (
          clipList.map((clip, index) => (
            <RecordingPreview
              key={clip.id}
              clip={clip}
              index={index}
              busy={busy}
              onSave={handleSaveRecording}
              onOpen={handleOpenRecording}
            />
          ))
        )}
      </View>

      <View style={styles.markerPanel}>
        <Text style={styles.sectionTitle}>Markers</Text>
        {markerList.length === 0 ? (
          <Text style={styles.emptyText}>No issue markers yet.</Text>
        ) : (
          markerList.map((marker, index) => (
            <View key={marker.id} style={styles.markerRow}>
              <Text style={styles.markerIndex}>{index + 1}</Text>
              <Text style={styles.markerText}>
                {Math.floor(marker.offsetMs / 1000)}s into recording
              </Text>
            </View>
          ))
        )}
      </View>
    </ScrollView>
  );
}

function RecordingPreview({
  clip,
  index,
  busy,
  onSave,
  onOpen,
}: {
  clip: CaptureIssueClip;
  index: number;
  busy: boolean;
  onSave: (recordingPath: string) => void;
  onOpen: (recordingPath: string) => void;
}) {
  const recordingUri = clip.recordingPath.startsWith("file://")
    ? clip.recordingPath
    : `file://${clip.recordingPath}`;
  const player = useVideoPlayer(recordingUri);

  return (
    <View style={styles.previewPanel}>
      <Text style={styles.previewTitle}>
        {clip.partIndex && clip.partCount
          ? `${clip.markerId ? "Issue footage" : "Recent capture"} · part ${clip.partIndex} of ${clip.partCount}`
          : clip.markerId
            ? `Issue clip ${index + 1}`
            : "Recent rolling capture"}
      </Text>
      <Text style={styles.metaText}>
        {Math.round(clip.durationMs / 1000)}s of video
        {clip.markerOffsetMs !== undefined
          ? ` · issue at ${Math.floor(clip.markerOffsetMs / 1000)}s`
          : ""}
      </Text>
      <VideoView
        player={player}
        style={styles.previewVideo}
        contentFit="contain"
        nativeControls
      />
      <View style={styles.recordingActions}>
        <Pressable
          disabled={busy}
          onPress={() => onSave(clip.recordingPath)}
          style={({ pressed }) => [
            styles.secondaryButton,
            (busy || pressed) && styles.buttonPressed,
          ]}
        >
          <Text style={styles.secondaryButtonText}>Save to device</Text>
        </Pressable>
        <Pressable
          disabled={busy}
          onPress={() => onOpen(clip.recordingPath)}
          style={({ pressed }) => [
            styles.secondaryButton,
            (busy || pressed) && styles.buttonPressed,
          ]}
        >
          <Text style={styles.secondaryButtonText}>Open in another app</Text>
        </Pressable>
      </View>
    </View>
  );
}

function getErrorMessage(error: unknown) {
  return error instanceof Error ? error.message : "Unexpected native error.";
}

const styles = StyleSheet.create({
  container: {
    flex: 1,
    backgroundColor: "#F7F7F2",
  },
  content: {
    gap: 18,
    padding: 20,
  },
  statusPanel: {
    gap: 8,
    padding: 18,
    borderRadius: 8,
    backgroundColor: "#FFFFFF",
    borderColor: "#D9E2E7",
    borderWidth: 1,
  },
  permissionPanel: {
    flexDirection: "row",
    alignItems: "center",
    gap: 12,
    padding: 14,
    borderRadius: 8,
    backgroundColor: "#EAF1F2",
    borderColor: "#CAD9DD",
    borderWidth: 1,
  },
  permissionCopy: {
    flex: 1,
    gap: 5,
  },
  permissionTitle: {
    color: "#1F2933",
    fontSize: 15,
    fontWeight: "800",
  },
  permissionButton: {
    alignItems: "center",
    justifyContent: "center",
    minHeight: 42,
    paddingHorizontal: 14,
    borderRadius: 8,
    backgroundColor: "#326273",
  },
  permissionButtonText: {
    color: "#FFFFFF",
    fontSize: 14,
    fontWeight: "800",
  },
  label: {
    color: "#627D86",
    fontSize: 12,
    fontWeight: "700",
    textTransform: "uppercase",
  },
  statusText: {
    color: "#1F2933",
    fontSize: 30,
    fontWeight: "800",
  },
  metaText: {
    color: "#52616B",
    fontSize: 14,
  },
  controls: {
    flexDirection: "row",
    gap: 12,
  },
  button: {
    flex: 1,
    alignItems: "center",
    justifyContent: "center",
    minHeight: 52,
    borderRadius: 8,
  },
  startButton: {
    backgroundColor: "#326273",
  },
  pauseButton: {
    backgroundColor: "#E0A458",
  },
  resumeButton: {
    backgroundColor: "#326273",
  },
  pauseButtonText: {
    color: "#1F2933",
  },
  stopButton: {
    backgroundColor: "#9B2226",
  },
  buttonPressed: {
    opacity: 0.45,
  },
  buttonText: {
    color: "#FFFFFF",
    fontSize: 15,
    fontWeight: "800",
  },
  markerButton: {
    alignItems: "center",
    justifyContent: "center",
    minHeight: 64,
    borderRadius: 8,
    backgroundColor: "#E0A458",
  },
  markerButtonPressed: {
    opacity: 0.5,
  },
  markerButtonText: {
    color: "#1F2933",
    fontSize: 18,
    fontWeight: "900",
  },
  recordingActions: {
    flexDirection: "row",
    gap: 12,
  },
  clipPanel: {
    gap: 12,
  },
  previewPanel: {
    gap: 8,
    padding: 12,
    borderRadius: 8,
    backgroundColor: "#FFFFFF",
    borderColor: "#D9E2E7",
    borderWidth: 1,
  },
  previewTitle: {
    color: "#1F2933",
    fontSize: 16,
    fontWeight: "800",
  },
  previewVideo: {
    width: "100%",
    height: 210,
    backgroundColor: "#101820",
  },
  secondaryButton: {
    flex: 1,
    alignItems: "center",
    justifyContent: "center",
    minHeight: 48,
    borderRadius: 8,
    backgroundColor: "#FFFFFF",
    borderColor: "#326273",
    borderWidth: 1,
  },
  secondaryButtonText: {
    color: "#326273",
    fontSize: 14,
    fontWeight: "800",
  },
  recoveryNote: {
    color: "#805B16",
    fontSize: 14,
    lineHeight: 20,
  },
  markerPanel: {
    gap: 12,
  },
  sectionTitle: {
    color: "#1F2933",
    fontSize: 20,
    fontWeight: "800",
  },
  emptyText: {
    color: "#627D86",
    fontSize: 15,
  },
  markerRow: {
    alignItems: "center",
    flexDirection: "row",
    gap: 12,
    minHeight: 44,
    borderBottomColor: "#D9E2E7",
    borderBottomWidth: 1,
  },
  markerIndex: {
    color: "#326273",
    fontSize: 15,
    fontWeight: "900",
    width: 24,
  },
  markerText: {
    color: "#1F2933",
    fontSize: 16,
  },
});
