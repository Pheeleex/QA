import { create } from "zustand";

import type {
  CaptureIssueClip,
  CaptureMarker,
  CaptureRestoreResult,
} from "../types";

type CaptureState = {
  isRecording: boolean;
  isPaused: boolean;
  isFinalizing: boolean;
  elapsedMs: number;
  startedAt?: number;
  markers: CaptureMarker[];
  clips: CaptureIssueClip[];
  recovered: boolean;
  startSession: (status: { startedAt?: number; elapsedMs: number }) => void;
  stopSession: (clips: CaptureIssueClip[], markers: CaptureMarker[]) => void;
  restoreSession: (result: CaptureRestoreResult) => void;
  addMarker: (marker: CaptureMarker) => void;
  updateRecorderStatus: (status: {
    isRecording: boolean;
    isPaused: boolean;
    isFinalizing: boolean;
    elapsedMs: number;
  }) => void;
};

export const useCaptureStore = create<CaptureState>((set) => ({
  isRecording: false,
  isPaused: false,
  isFinalizing: false,
  elapsedMs: 0,
  markers: [],
  clips: [],
  recovered: false,
  startSession: ({ startedAt, elapsedMs }) =>
    set({
      isRecording: true,
      isPaused: false,
      isFinalizing: false,
      elapsedMs,
      startedAt: startedAt ?? Date.now(),
      markers: [],
      clips: [],
      recovered: false,
    }),
  stopSession: (clips, markers) =>
    set({
      isRecording: false,
      isPaused: false,
      isFinalizing: false,
      elapsedMs: 0,
      clips,
      markers,
      recovered: false,
    }),
  restoreSession: (result) =>
    set({
      isRecording: result.isRecording ?? false,
      isPaused: result.isPaused ?? false,
      isFinalizing: result.isFinalizing ?? false,
      elapsedMs: result.elapsedMs ?? 0,
      startedAt: result.startedAt,
      markers: result.markers ?? [],
      clips: result.clips ?? [],
      recovered: result.recovered ?? false,
    }),
  addMarker: (marker) =>
    set((state) => ({ markers: [...state.markers, marker] })),
  updateRecorderStatus: (status) =>
    set((state) => {
      if (
        state.isRecording === status.isRecording &&
        state.isPaused === status.isPaused &&
        state.isFinalizing === status.isFinalizing &&
        state.elapsedMs === status.elapsedMs
      ) {
        return state;
      }
      return { ...state, ...status };
    }),
}));
