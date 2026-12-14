export interface VideoCaptureOptions {
  video?: boolean;
  audio?: boolean;
  facingMode?: 'user' | 'environment';
  deviceId?: string;
}

export type VideoResolutionTier = '4K' | '2K' | '1080p' | 'HD';

const HIGH_RES_VIDEO_TIERS: Array<Pick<MediaTrackConstraints, 'width' | 'height' | 'frameRate'>> = [
  // 1. 4K UHD (2160p)
  {
    width: { min: 2560, ideal: 3840 },
    height: { min: 1440, ideal: 2160 },
    frameRate: { ideal: 30, max: 60 },
  },
  // 2. 1440p QHD
  {
    width: { min: 1920, ideal: 2560 },
    height: { min: 1080, ideal: 1440 },
    frameRate: { ideal: 30, max: 60 },
  },
  // 3. 1080p Full HD
  {
    width: { min: 1280, ideal: 1920 },
    height: { min: 720, ideal: 1080 },
    frameRate: { ideal: 30 },
  },
  // 4. 720p HD
  {
    width: { ideal: 1280 },
    height: { ideal: 720 },
    frameRate: { ideal: 30 },
  },
];

export const CLEAN_AUDIO_CONSTRAINTS: MediaTrackConstraints = {
  echoCancellation: true,
  noiseSuppression: true,
  autoGainControl: true,
};

/**
 * Builds an ordered constraint ladder prioritizing 4K UHD (3840x2160) capture
 * with smooth fallbacks down to 1440p -> 1080p -> 720p -> hardware default.
 */
export function build4kVideoConstraintCandidates(
  base: MediaTrackConstraints = {}
): MediaTrackConstraints[] {
  const withResizeNone = (c: MediaTrackConstraints): MediaTrackConstraints =>
    ({
      ...base,
      ...c,
      // Prevent browser from silently cropping/resizing native sensor frames when supported
      resizeMode: 'none',
    }) as MediaTrackConstraints;

  return [
    ...HIGH_RES_VIDEO_TIERS.map(withResizeNone),
    ...HIGH_RES_VIDEO_TIERS.map((tier) => ({ ...base, ...tier })),
    ...(Object.keys(base).length > 0 ? [base] : []),
    {
      width: { ideal: 3840 },
      height: { ideal: 2160 },
      frameRate: { ideal: 30 },
    },
  ];
}

/**
 * Applies 4K-friendly track hints and attempts an async post-capture constraint boost
 * on drivers that initially open in a lower resolution.
 */
export function prepareHighResVideoTrack(
  track: MediaStreamTrack | null | undefined,
  kind: 'camera' | 'screen' = 'camera'
): void {
  if (!track || track.kind !== 'video') return;
  try {
    if ('contentHint' in track) {
      track.contentHint = kind === 'screen' ? 'detail' : 'motion';
    }
  } catch {
    // Ignore unsupported contentHint
  }

  if (kind === 'camera' && typeof track.applyConstraints === 'function') {
    const settings = track.getSettings?.();
    const curW = settings?.width || 0;
    const curH = settings?.height || 0;
    if (curW < 3840 && curH < 2160) {
      void track
        .applyConstraints({
          width: { ideal: 3840 },
          height: { ideal: 2160 },
          frameRate: { ideal: 30 },
        })
        .catch(() => {});
    }
  }
}

/**
 * Acquires the highest clarity camera (+ optional clean audio) stream supported by the hardware,
 * targeting 4K UHD (3840x2160) first.
 */
export async function acquire4kMediaStream(opts: VideoCaptureOptions): Promise<MediaStream> {
  const wantAudio = opts.audio !== false;
  const wantVideo = opts.video !== false;

  if (!wantVideo) {
    if (!wantAudio) {
      return new MediaStream();
    }
    try {
      return await navigator.mediaDevices.getUserMedia({
        audio: CLEAN_AUDIO_CONSTRAINTS,
        video: false,
      });
    } catch {
      return await navigator.mediaDevices.getUserMedia({ audio: true, video: false });
    }
  }

  const baseVideo: MediaTrackConstraints = {};
  if (opts.deviceId) {
    baseVideo.deviceId = { exact: opts.deviceId };
  } else if (opts.facingMode) {
    baseVideo.facingMode = opts.facingMode;
  }

  const videoCandidates = build4kVideoConstraintCandidates(baseVideo);
  const audioOpt: boolean | MediaTrackConstraints = wantAudio ? CLEAN_AUDIO_CONSTRAINTS : false;

  let lastErr: unknown = null;
  for (const videoConstraint of videoCandidates) {
    try {
      const stream = await navigator.mediaDevices.getUserMedia({
        video: videoConstraint,
        audio: audioOpt,
      });
      stream.getVideoTracks().forEach((t) => prepareHighResVideoTrack(t, 'camera'));
      return stream;
    } catch (err) {
      lastErr = err;
      const name = (err as { name?: string })?.name;
      if (name === 'NotAllowedError' || name === 'SecurityError') {
        throw err;
      }
    }
  }

  // Retry once with plain boolean audio if audio constraints caused rejection
  if (wantAudio) {
    try {
      const stream = await navigator.mediaDevices.getUserMedia({
        video: {
          ...baseVideo,
          width: { ideal: 3840 },
          height: { ideal: 2160 },
          frameRate: { ideal: 30 },
        },
        audio: true,
      });
      stream.getVideoTracks().forEach((t) => prepareHighResVideoTrack(t, 'camera'));
      return stream;
    } catch {
      // Fall through to final fallback
    }
  }

  try {
    const stream = await navigator.mediaDevices.getUserMedia({
      video: Object.keys(baseVideo).length > 0 ? baseVideo : true,
      audio: wantAudio,
    });
    stream.getVideoTracks().forEach((t) => prepareHighResVideoTrack(t, 'camera'));
    return stream;
  } catch (err) {
    throw err || lastErr;
  }
}

/**
 * Reorders video transceiver codecs to prefer AV1 -> VP9 -> H264 before VP8,
 * enabling sharper high-resolution (4K/2K/1080p) encoding with lower compression blur.
 */
export function preferHighResVideoCodecs(pc: RTCPeerConnection): void {
  if (typeof RTCRtpSender === 'undefined' || typeof RTCRtpSender.getCapabilities !== 'function') {
    return;
  }
  const caps = RTCRtpSender.getCapabilities('video');
  if (!caps?.codecs?.length) return;

  const rankMime = (mimeType: string): number => {
    const m = mimeType.toLowerCase();
    if (m === 'video/av1') return 0;
    if (m === 'video/vp9') return 1;
    if (m === 'video/h264') return 2;
    if (m === 'video/h265' || m === 'video/hevc') return 3;
    if (m === 'video/vp8') return 4;
    // Auxiliary codecs (rtx, red, ulpfec, flexfec) stay last while keeping relative robustness
    return 5;
  };

  const sortedCodecs = [...caps.codecs].sort((a, b) => rankMime(a.mimeType) - rankMime(b.mimeType));

  for (const transceiver of pc.getTransceivers()) {
    const kind = transceiver.sender?.track?.kind || transceiver.receiver?.track?.kind;
    if (kind && kind !== 'video') continue;
    if (typeof transceiver.setCodecPreferences === 'function') {
      try {
        transceiver.setCodecPreferences(sortedCodecs);
      } catch {
        // Browser may reject codec list on audio transceiver or unsupported profile
      }
    }
  }
}

/**
 * Configures RTCRtpSender video encodings for crisp 4K UHD streaming:
 * - Up to 16 Mbps for camera, 12 Mbps for screen share
 * - scaleResolutionDownBy: 1 (no forced downscaling)
 * - degradationPreference: 'maintain-resolution' (prioritizes crystal-clear sharpness over frame drops)
 */
export function tuneVideoSendersFor4K(
  pc: RTCPeerConnection,
  screenTrackIds: Set<string> = new Set()
): void {
  preferHighResVideoCodecs(pc);

  for (const sender of pc.getSenders()) {
    if (!sender.track || sender.track.kind !== 'video') continue;
    const isScreen = screenTrackIds.has(sender.track.id);
    prepareHighResVideoTrack(sender.track, isScreen ? 'screen' : 'camera');

    try {
      const params = sender.getParameters();
      if (!params.encodings || params.encodings.length === 0) {
        params.encodings = [{}];
      }
      params.encodings[0].maxBitrate = isScreen ? 12_000_000 : 16_000_000;
      params.encodings[0].maxFramerate = isScreen ? 30 : 60;
      params.encodings[0].scaleResolutionDownBy = 1;
      (
        params.encodings[0] as RTCRtpEncodingParameters & { networkPriority?: string }
      ).networkPriority = 'high';
      (params as RTCRtpSendParameters & { degradationPreference?: string }).degradationPreference =
        'maintain-resolution';
      void sender.setParameters(params).catch(() => {});
    } catch {
      // Ignore browsers that disallow mutating encodings in current state
    }
  }
}

/**
 * Enhances video SDP bitrate hints so WebRTC bandwidth estimation starts and scales
 * aggressively up to 4K bitrates instead of staying throttled at default ~1.7 Mbps.
 */
export function boostVideoSdpBitrate(sdp: string, maxKbps = 18000, startKbps = 4500): string {
  if (!sdp || !sdp.includes('m=video')) return sdp;

  const sections = sdp.split('\r\nm=');
  const updated = sections.map((section, idx) => {
    const full = idx === 0 ? section : `m=${section}`;
    if (!full.startsWith('m=video')) return full;

    const lines = full.split('\r\n');
    const filtered = lines.filter((line) => !line.startsWith('b=AS:') && !line.startsWith('b=TIAS:'));
    const out: string[] = [];

    for (let i = 0; i < filtered.length; i += 1) {
      let line = filtered[i];
      if (line.startsWith('c=IN')) {
        out.push(line);
        out.push(`b=AS:${maxKbps}`);
        continue;
      }
      if (line.startsWith('a=fmtp:')) {
        if (
          !line.includes('x-google-max-bitrate') &&
          !line.includes('x-google-start-bitrate')
        ) {
          line = `${line};x-google-min-bitrate=1200;x-google-start-bitrate=${startKbps};x-google-max-bitrate=${maxKbps}`;
        }
      }
      out.push(line);
    }

    // Ensure b=AS exists even if c=IN wasn't inside this section
    if (!out.some((l) => l.startsWith('b=AS:'))) {
      out.splice(1, 0, `b=AS:${maxKbps}`);
    }
    return out.join('\r\n');
  });

  return updated.join('\r\nm=');
}

/**
 * Classifies an active MediaStream's video resolution into 4K / 2K / 1080p / HD.
 */
export function classifyStreamResolutionTier(
  stream: MediaStream | null | undefined
): VideoResolutionTier {
  const track = stream?.getVideoTracks().find((t) => t.readyState === 'live');
  if (!track) return 'HD';
  const settings = track.getSettings?.();
  const w = settings?.width || 0;
  const h = settings?.height || 0;
  const longSide = Math.max(w, h);
  const shortSide = Math.min(w, h);

  if (longSide >= 3500 || shortSide >= 2000) return '4K';
  if (longSide >= 2400 || shortSide >= 1350) return '2K';
  if (longSide >= 1800 || shortSide >= 1000) return '1080p';
  return 'HD';
}
