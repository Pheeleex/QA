import { requireNativeModule } from "expo-modules-core";
import { Platform } from "react-native";

import type {
  CaptureIssueClip,
  CaptureMarker,
  CaptureRestoreResult,
} from "../types";

export type CaptureStartResult = {
  startedAt?: number;
  recordingPath?: string;
  elapsedMs: number;
};

export type CaptureStopResult = {
  clips: CaptureIssueClip[];
  markers: CaptureMarker[];
};

export type CaptureStatus = {
  isRecording: boolean;
  isPaused: boolean;
  isFinalizing: boolean;
  elapsedMs: number;
  overlayPermission: boolean;
  startedAt?: number;
  recordingPath?: string;
};

export type RecordingExportResult = {
  recordingUri: string;
};

type CaptureRecorderNativeModule = {
  startCapture(): Promise<CaptureStartResult>;
  stopCapture(): Promise<CaptureStopResult>;
  requestOverlayPermission(): Promise<boolean>;
  togglePause(): Promise<boolean>;
  markIssue(): Promise<CaptureMarker>;
  restoreCapture(): Promise<CaptureRestoreResult>;
  saveRecording(recordingPath: string): Promise<RecordingExportResult>;
  openRecording(recordingPath: string): Promise<RecordingExportResult>;
  getStatus(): CaptureStatus;
};

export async function startCapture() {
  return getNativeModule().startCapture();
}

export async function stopCapture() {
  return getNativeModule().stopCapture();
}

export async function requestOverlayPermission() {
  const nativeModule = getNativeModule();
  const methodType = typeof nativeModule.requestOverlayPermission;
  console.log("[captureRecorder] requestOverlayPermission bridge", {
    platform: Platform.OS,
    methodType,
    availableMethods: Object.keys(nativeModule),
  });

  if (methodType !== "function") {
    const error = new Error(
      "QACaptureRecorder.requestOverlayPermission is missing from this Android build. Rebuild and reinstall the development client."
    );
    console.error("[captureRecorder] native overlay permission method missing", error);
    throw error;
  }

  console.log("[captureRecorder] calling native requestOverlayPermission");
  const granted = await nativeModule.requestOverlayPermission();
  console.log("[captureRecorder] native requestOverlayPermission resolved", { granted });
  return granted;
}

export async function togglePause() {
  return getNativeModule().togglePause();
}

export async function markIssue() {
  return getNativeModule().markIssue();
}

export async function restoreCapture() {
  return getNativeModule().restoreCapture();
}

export async function getCaptureStatus() {
  return getNativeModule().getStatus();
}

export async function saveRecording(recordingPath: string) {
  return getNativeModule().saveRecording(recordingPath);
}

export async function openRecording(recordingPath: string) {
  return getNativeModule().openRecording(recordingPath);
}

function getNativeModule() {
  if (Platform.OS !== "android") {
    throw new Error("Screen capture POC is only available on Android.");
  }

  return requireNativeModule<CaptureRecorderNativeModule>("QACaptureRecorder");
}
