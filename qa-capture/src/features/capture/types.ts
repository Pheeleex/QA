export type CaptureMarker = {
  id: string;
  capturedAt: number;
  offsetMs: number;
};

export type CaptureIssueClip = {
  id: string;
  recordingPath: string;
  startOffsetMs: number;
  durationMs: number;
  markerId?: string;
  markerOffsetMs?: number;
  partIndex?: number;
  partCount?: number;
};

export type CaptureRestoreResult = {
  isRecording?: boolean;
  isPaused?: boolean;
  isFinalizing?: boolean;
  elapsedMs?: number;
  startedAt?: number;
  markers?: CaptureMarker[];
  clips?: CaptureIssueClip[];
  recovered?: boolean;
};
