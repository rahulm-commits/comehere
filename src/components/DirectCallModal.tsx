import React, { useEffect, useRef, useState } from 'react';
import { createPortal } from 'react-dom';
import {
  ArrowLeft,
  Maximize2,
  Mic,
  MicOff,
  Minimize2,
  MonitorOff,
  MonitorUp,
  Phone,
  PhoneOff,
  RefreshCw,
  Sparkles,
  Video,
  VideoOff,
  Volume2,
  X,
} from 'lucide-react';
import { acquireCameraStreamForFacing } from '../lib/camera';
import { createLensPipeline, LENS_OPTIONS, LensId, LensPipeline } from '../lib/videoLenses';
import {
  clearOverlayHistoryOnUnmount,
  ensureOverlayHistoryActivated,
  popOverlayHistoryIfActive,
  pushOverlayHistory,
} from '../lib/callHistory';
import {
  clearOngoingCallNotification,
  requestCallNotificationPermission,
  showOngoingCallNotification,
  syncCallMediaSession,
} from '../lib/callNotification';
import { IncomingCallInfo, PublicProfile, RtcSignalMessage } from '../types';
import {
  canUseNativeScreenShare,
  classifyScreenShareError,
  requestNativeDisplayMedia,
  ScreenCaptureIssue,
  StageShareModal,
  StageShareResult,
} from './StageShareModal';

interface DirectCallModalProps {
  currentUser: PublicProfile;
  callState: {
    callId: string;
    peer: PublicProfile;
    mode: 'video' | 'audio';
    direction: 'outgoing' | 'incoming';
    status: 'ringing' | 'active';
  };
  minimized: boolean;
  onMinimizedChange: (minimized: boolean) => void;
  callBarHost: HTMLElement | null;
  onAcceptIncoming: (invite: IncomingCallInfo) => void;
  onDeclineIncoming: (invite: IncomingCallInfo) => void;
  onEndCall: () => void;
  onSendRtcSignal: (opts: {
    toUid: string;
    callId: string;
    signalType: 'offer' | 'answer' | 'ice' | 'ready';
    payload: unknown;
  }) => void;
  registerDirectRtcHandler: (handler: ((sig: RtcSignalMessage) => void) | null) => void;
}

const RTC_CONFIG: RTCConfiguration = {
  iceServers: [
    { urls: 'stun:stun.l.google.com:19302' },
    { urls: 'stun:stun1.l.google.com:19302' },
    { urls: 'stun:stun2.l.google.com:19302' },
    { urls: 'stun:stun.cloudflare.com:3478' },
  ],
};

function formatDuration(seconds: number): string {
  const m = Math.floor(seconds / 60);
  const s = seconds % 60;
  return `${String(m).padStart(2, '0')}:${String(s).padStart(2, '0')}`;
}

export const DirectCallModal: React.FC<DirectCallModalProps> = ({
  currentUser,
  callState,
  minimized,
  onMinimizedChange,
  callBarHost,
  onAcceptIncoming,
  onDeclineIncoming,
  onEndCall,
  onSendRtcSignal,
  registerDirectRtcHandler,
}) => {
  const [micOn, setMicOn] = useState(true);
  const [camOn, setCamOn] = useState(callState.mode === 'video');
  const [facingMode, setFacingMode] = useState<'user' | 'environment'>('user');
  const [selectedLens, setSelectedLens] = useState<LensId>('none');
  const [lensMenuOpen, setLensMenuOpen] = useState(false);
  const [screenSharing, setScreenSharing] = useState(false);
  const [stageShareOpen, setStageShareOpen] = useState(false);
  const [stageShareIssue, setStageShareIssue] = useState<ScreenCaptureIssue>(null);
  const [autoplayBlocked, setAutoplayBlocked] = useState(false);
  const [notice, setNotice] = useState<string | null>(null);
  const [connState, setConnState] = useState<'connecting' | 'connected' | 'reconnecting'>('connecting');
  const [elapsedSec, setElapsedSec] = useState(0);

  const [localStreamState, setLocalStreamState] = useState<MediaStream | null>(null);
  const [remoteCamStream, setRemoteCamStream] = useState<MediaStream | null>(null);
  const [remoteScreenStream, setRemoteScreenStream] = useState<MediaStream | null>(null);
  const [remoteHasVideo, setRemoteHasVideo] = useState(false);

  const localVideoRef = useRef<HTMLVideoElement | null>(null);
  const remoteVideoRef = useRef<HTMLVideoElement | null>(null);
  const remoteScreenRef = useRef<HTMLVideoElement | null>(null);
  const remoteAudioRef = useRef<HTMLAudioElement | null>(null);
  const miniVideoRef = useRef<HTMLVideoElement | null>(null);

  const pcRef = useRef<RTCPeerConnection | null>(null);
  const rawStreamRef = useRef<MediaStream | null>(null);
  const lensPipelineRef = useRef<LensPipeline | null>(null);
  const selectedLensRef = useRef<LensId>('none');
  selectedLensRef.current = selectedLens;
  const localStreamRef = useRef<MediaStream | null>(null);
  const screenStreamRef = useRef<MediaStream | null>(null);
  const screenCleanupRef = useRef<(() => void) | null>(null);
  const pendingIceRef = useRef<RTCIceCandidateInit[]>([]);
  const queuedSignalsRef = useRef<RtcSignalMessage[]>([]);
  const remoteStreamRolesRef = useRef<Record<string, 'camera' | 'screen'>>({});
  const makingOfferRef = useRef(false);
  const mediaReadyRef = useRef(false);
  const initialOfferSentRef = useRef(false);
  const readySentRef = useRef(false);
  const callStateRef = useRef(callState);
  callStateRef.current = callState;
  const minimizedRef = useRef(minimized);
  minimizedRef.current = minimized;
  const notifRequestedRef = useRef(false);

  const requestNotifOnce = () => {
    if (!notifRequestedRef.current) {
      notifRequestedRef.current = true;
      void requestCallNotificationPermission();
    }
  };

  const expandCall = () => {
    requestNotifOnce();
    minimizedRef.current = false;
    pushOverlayHistory('call', callState.callId);
    onMinimizedChange(false);
  };

  const minimizeCall = () => {
    requestNotifOnce();
    minimizedRef.current = true;
    onMinimizedChange(true);
    popOverlayHistoryIfActive(callState.callId);
  };

  useEffect(() => {
    if (!minimized) {
      pushOverlayHistory('call', callState.callId);
    }
  }, [minimized, callState.callId]);

  useEffect(() => {
    return () => {
      clearOverlayHistoryOnUnmount(callState.callId);
    };
  }, [callState.callId]);

  const buildOutboundStream = (raw: MediaStream, lens: LensId): MediaStream => {
    const audioTracks = raw.getAudioTracks();
    const rawVideoTracks = raw.getVideoTracks();
    if (rawVideoTracks.length === 0) {
      if (lensPipelineRef.current) {
        lensPipelineRef.current.destroy();
        lensPipelineRef.current = null;
      }
      return new MediaStream(audioTracks);
    }
    if (lens === 'none') {
      if (lensPipelineRef.current) {
        lensPipelineRef.current.destroy();
        lensPipelineRef.current = null;
      }
      return new MediaStream([...audioTracks, rawVideoTracks[0]]);
    }
    if (!lensPipelineRef.current) {
      const pipeline = createLensPipeline(new MediaStream([rawVideoTracks[0]]), lens);
      if (pipeline) {
        lensPipelineRef.current = pipeline;
        return new MediaStream([...audioTracks, pipeline.track]);
      }
    } else {
      lensPipelineRef.current.setLens(lens);
      lensPipelineRef.current.setSourceStream(new MediaStream([rawVideoTracks[0]]));
      return new MediaStream([...audioTracks, lensPipelineRef.current.track]);
    }
    return new MediaStream([...audioTracks, rawVideoTracks[0]]);
  };

  const getLocalStreamRoles = (): Record<string, 'camera' | 'screen'> => {
    const roles: Record<string, 'camera' | 'screen'> = {};
    if (localStreamRef.current) roles[localStreamRef.current.id] = 'camera';
    if (screenStreamRef.current) roles[screenStreamRef.current.id] = 'screen';
    return roles;
  };

  const syncLocalTracksToPc = (pc: RTCPeerConnection) => {
    const existingIds = new Set(pc.getSenders().map((s) => s.track?.id).filter(Boolean));
    if (localStreamRef.current) {
      for (const t of localStreamRef.current.getTracks()) {
        if (!existingIds.has(t.id)) {
          pc.addTrack(t, localStreamRef.current);
        }
      }
    }
    if (screenStreamRef.current) {
      for (const t of screenStreamRef.current.getTracks()) {
        if (!existingIds.has(t.id)) {
          pc.addTrack(t, screenStreamRef.current);
        }
      }
    }
  };

  const ensurePc = () => {
    if (pcRef.current) return pcRef.current;
    const pc = new RTCPeerConnection(RTC_CONFIG);
    pcRef.current = pc;

    syncLocalTracksToPc(pc);

    pc.onicecandidate = (e) => {
      if (e.candidate) {
        onSendRtcSignal({
          toUid: callStateRef.current.peer.uid,
          callId: callStateRef.current.callId,
          signalType: 'ice',
          payload: e.candidate.toJSON(),
        });
      }
    };

    pc.onconnectionstatechange = () => {
      if (pc.connectionState === 'connected') {
        setConnState('connected');
      } else if (pc.connectionState === 'disconnected' || pc.connectionState === 'failed') {
        setConnState('reconnecting');
        if (pc.connectionState === 'failed') {
          pc.restartIce();
        }
      }
    };

    pc.ontrack = (e) => {
      const incoming = e.streams[0] || new MediaStream([e.track]);
      const role = remoteStreamRolesRef.current[incoming.id] || 'camera';

      const refreshVideoFlag = (stream: MediaStream | null) => {
        if (!stream) {
          setRemoteHasVideo(false);
          return;
        }
        const liveVid = stream.getVideoTracks().some((t) => t.readyState === 'live' && !t.muted);
        setRemoteHasVideo(liveVid || stream.getVideoTracks().some((t) => t.readyState === 'live'));
      };

      if (role === 'screen') {
        setRemoteScreenStream((prev) => {
          const map = new Map<string, MediaStreamTrack>();
          prev?.getTracks().forEach((t) => {
            if (t.readyState !== 'ended' && t.kind !== e.track.kind) map.set(t.id, t);
          });
          incoming.getTracks().forEach((t) => {
            if (t.readyState !== 'ended') map.set(t.id, t);
          });
          map.set(e.track.id, e.track);
          return new MediaStream(Array.from(map.values()));
        });
      } else {
        setRemoteCamStream((prev) => {
          const map = new Map<string, MediaStreamTrack>();
          prev?.getTracks().forEach((t) => {
            if (t.readyState !== 'ended' && t.kind !== e.track.kind) map.set(t.id, t);
          });
          incoming.getTracks().forEach((t) => {
            if (t.readyState !== 'ended') map.set(t.id, t);
          });
          map.set(e.track.id, e.track);
          const fresh = new MediaStream(Array.from(map.values()));
          refreshVideoFlag(fresh);
          return fresh;
        });
      }

      e.track.onunmute = () => {
        if (role === 'camera' && e.track.kind === 'video') {
          setRemoteHasVideo(true);
        }
      };
      e.track.onmute = () => {
        if (role === 'camera' && e.track.kind === 'video') {
          setRemoteHasVideo(false);
        }
      };
      e.track.onended = () => {
        if (role === 'screen') {
          setRemoteScreenStream(null);
        } else if (e.track.kind === 'video') {
          setRemoteHasVideo(false);
        }
      };
    };

    return pc;
  };

  const sendOffer = async () => {
    const pc = ensurePc();
    if (makingOfferRef.current) return;
    makingOfferRef.current = true;
    try {
      syncLocalTracksToPc(pc);
      if (pc.getTransceivers().length === 0) {
        pc.addTransceiver('audio', { direction: 'recvonly' });
        if (callStateRef.current.mode === 'video') {
          pc.addTransceiver('video', { direction: 'recvonly' });
        }
      }
      const offer = await pc.createOffer();
      if (pc.signalingState !== 'stable') return;
      await pc.setLocalDescription(offer);
      initialOfferSentRef.current = true;
      onSendRtcSignal({
        toUid: callStateRef.current.peer.uid,
        callId: callStateRef.current.callId,
        signalType: 'offer',
        payload: {
          sdp: pc.localDescription,
          streamRoles: getLocalStreamRoles(),
        },
      });
    } catch {
      // ignore transient glare
    } finally {
      makingOfferRef.current = false;
    }
  };

  const processRtcSignal = async (sig: RtcSignalMessage) => {
    if (sig.callId !== callStateRef.current.callId) return;

    if (sig.signalType === 'ready') {
      if (callStateRef.current.direction === 'outgoing' && !initialOfferSentRef.current) {
        await sendOffer();
      }
      return;
    }

    const pc = ensurePc();
    const polite = currentUser.uid < callStateRef.current.peer.uid;

    if (sig.signalType === 'offer') {
      const raw = sig.payload as
        | { sdp: RTCSessionDescriptionInit; streamRoles?: Record<string, 'camera' | 'screen'> }
        | RTCSessionDescriptionInit;
      const sdp = 'sdp' in raw && typeof raw.sdp === 'object' ? raw.sdp : (raw as RTCSessionDescriptionInit);
      if ('streamRoles' in raw && raw.streamRoles) {
        remoteStreamRolesRef.current = { ...remoteStreamRolesRef.current, ...raw.streamRoles };
      }

      const offerCollision = makingOfferRef.current || pc.signalingState !== 'stable';
      if (!polite && offerCollision) return;
      if (offerCollision && polite) {
        await pc.setLocalDescription({ type: 'rollback' }).catch(() => {});
      }

      await pc.setRemoteDescription(new RTCSessionDescription(sdp));
      for (const ice of pendingIceRef.current) {
        await pc.addIceCandidate(new RTCIceCandidate(ice)).catch(() => {});
      }
      pendingIceRef.current = [];

      syncLocalTracksToPc(pc);
      const answer = await pc.createAnswer();
      await pc.setLocalDescription(answer);
      onSendRtcSignal({
        toUid: callStateRef.current.peer.uid,
        callId: callStateRef.current.callId,
        signalType: 'answer',
        payload: {
          sdp: pc.localDescription,
          streamRoles: getLocalStreamRoles(),
        },
      });
    } else if (sig.signalType === 'answer') {
      const raw = sig.payload as
        | { sdp: RTCSessionDescriptionInit; streamRoles?: Record<string, 'camera' | 'screen'> }
        | RTCSessionDescriptionInit;
      const sdp = 'sdp' in raw && typeof raw.sdp === 'object' ? raw.sdp : (raw as RTCSessionDescriptionInit);
      if ('streamRoles' in raw && raw.streamRoles) {
        remoteStreamRolesRef.current = { ...remoteStreamRolesRef.current, ...raw.streamRoles };
      }
      if (pc.signalingState !== 'have-local-offer') return;
      await pc.setRemoteDescription(new RTCSessionDescription(sdp));
      for (const ice of pendingIceRef.current) {
        await pc.addIceCandidate(new RTCIceCandidate(ice)).catch(() => {});
      }
      pendingIceRef.current = [];
    } else if (sig.signalType === 'ice') {
      const ice = sig.payload as RTCIceCandidateInit;
      if (pc.remoteDescription) {
        await pc.addIceCandidate(new RTCIceCandidate(ice)).catch(() => {});
      } else {
        pendingIceRef.current.push(ice);
      }
    }
  };

  useEffect(() => {
    registerDirectRtcHandler((sig) => {
      if (sig.callId !== callStateRef.current.callId) return;
      if (!mediaReadyRef.current) {
        queuedSignalsRef.current.push(sig);
        return;
      }
      void processRtcSignal(sig);
    });
    return () => {
      registerDirectRtcHandler(null);
    };
  }, [callState.callId]);

  useEffect(() => {
    if (callState.status !== 'active') return;
    let mounted = true;
    let fallbackTimer: ReturnType<typeof setTimeout> | null = null;

    const startMediaAndHandshake = async () => {
      let stream: MediaStream | null = null;
      if (navigator.mediaDevices?.getUserMedia) {
        try {
          stream = await navigator.mediaDevices.getUserMedia({
            video: callState.mode === 'video' ? { facingMode } : false,
            audio: true,
          });
        } catch {
          if (callState.mode === 'video') {
            try {
              stream = await navigator.mediaDevices.getUserMedia({
                video: false,
                audio: true,
              });
              setCamOn(false);
              setNotice('Camera unavailable — connected with audio only.');
            } catch {
              setCamOn(false);
              setMicOn(false);
              setNotice('Mic & camera permission blocked. Check browser settings.');
            }
          } else {
            setMicOn(false);
            setNotice('Microphone permission was blocked.');
          }
        }
      }

      if (!mounted) {
        stream?.getTracks().forEach((t) => t.stop());
        return;
      }

      if (stream) {
        rawStreamRef.current = stream;
        const outbound = buildOutboundStream(stream, selectedLensRef.current);
        localStreamRef.current = outbound;
        setLocalStreamState(outbound);
        setMicOn(stream.getAudioTracks().length > 0);
        setCamOn(stream.getVideoTracks().length > 0 && callState.mode === 'video');
      }

      ensurePc();
      mediaReadyRef.current = true;

      const queued = [...queuedSignalsRef.current];
      queuedSignalsRef.current = [];
      for (const sig of queued) {
        await processRtcSignal(sig);
      }

      if (callState.direction === 'incoming' && !readySentRef.current) {
        readySentRef.current = true;
        onSendRtcSignal({
          toUid: callState.peer.uid,
          callId: callState.callId,
          signalType: 'ready',
          payload: null,
        });
      } else if (callState.direction === 'outgoing') {
        fallbackTimer = setTimeout(() => {
          if (mounted && !initialOfferSentRef.current) {
            void sendOffer();
          }
        }, 900);
      }
    };

    void startMediaAndHandshake();

    return () => {
      mounted = false;
      if (fallbackTimer) clearTimeout(fallbackTimer);
    };
  }, [callState.status, callState.callId]);

  useEffect(() => {
    if (localVideoRef.current) {
      localVideoRef.current.srcObject = localStreamState;
    }
  }, [localStreamState, camOn]);

  useEffect(() => {
    if (remoteVideoRef.current) {
      remoteVideoRef.current.srcObject = remoteCamStream;
      if (remoteCamStream) {
        remoteVideoRef.current.play().catch(() => {});
      }
    }
    if (remoteAudioRef.current) {
      remoteAudioRef.current.srcObject = remoteCamStream;
      if (remoteCamStream && remoteCamStream.getAudioTracks().length > 0) {
        remoteAudioRef.current.play().catch((err) => {
          if (err?.name === 'NotAllowedError') {
            setAutoplayBlocked(true);
          }
        });
      }
    }
  }, [remoteCamStream]);

  useEffect(() => {
    if (remoteScreenRef.current) {
      remoteScreenRef.current.srcObject = remoteScreenStream;
      if (remoteScreenStream) {
        remoteScreenRef.current.play().catch((err) => {
          if (err?.name === 'NotAllowedError') {
            setAutoplayBlocked(true);
          }
        });
      }
    }
  }, [remoteScreenStream]);

  useEffect(() => {
    if (callState.status !== 'active') return;
    const id = setInterval(() => setElapsedSec((s) => s + 1), 1000);
    return () => clearInterval(id);
  }, [callState.status]);

  useEffect(() => {
    if (callState.status === 'active' && !notifRequestedRef.current) {
      notifRequestedRef.current = true;
      void requestCallNotificationPermission();
    }
  }, [callState.status]);

  useEffect(() => {
    const miniStream =
      remoteScreenStream ||
      (remoteCamStream && remoteHasVideo ? remoteCamStream : null) ||
      (camOn ? localStreamState : null);
    if (miniVideoRef.current) {
      miniVideoRef.current.srcObject = miniStream;
      if (miniStream) {
        miniVideoRef.current.play().catch(() => {});
      }
    }
  }, [minimized, remoteScreenStream, remoteCamStream, remoteHasVideo, camOn, localStreamState]);

  useEffect(() => {
    syncCallMediaSession({
      active: true,
      peerName: callState.peer.displayName,
      peerPhoto: callState.peer.photoUrl,
      mode: callState.mode,
    });

    return () => {
      syncCallMediaSession({
        active: false,
        peerName: '',
        mode: callState.mode,
      });
    };
  }, [callState.callId, callState.peer.displayName, callState.peer.photoUrl, callState.mode]);

  useEffect(() => {
    const statusText =
      callState.status === 'ringing'
        ? callState.direction === 'incoming'
          ? `Incoming ${callState.mode} call`
          : 'Calling...'
        : connState === 'connected'
          ? formatDuration(elapsedSec)
          : connState === 'reconnecting'
            ? 'Reconnecting...'
            : 'Connecting...';

    const syncSystemNotification = () => {
      if (minimized || document.hidden) {
        void showOngoingCallNotification({
          peerName: callState.peer.displayName,
          mode: callState.mode,
          statusLabel: statusText,
          onRestore: expandCall,
        });
      } else {
        void clearOngoingCallNotification();
      }
    };

    syncSystemNotification();
    document.addEventListener('visibilitychange', syncSystemNotification);
    return () => {
      document.removeEventListener('visibilitychange', syncSystemNotification);
    };
  }, [
    minimized,
    callState.status,
    callState.direction,
    callState.mode,
    callState.peer.displayName,
    connState,
    elapsedSec,
  ]);

  useEffect(() => {
    return () => {
      void clearOngoingCallNotification();
      lensPipelineRef.current?.destroy();
      lensPipelineRef.current = null;
      rawStreamRef.current?.getTracks().forEach((t) => t.stop());
      localStreamRef.current?.getTracks().forEach((t) => t.stop());
      screenStreamRef.current?.getTracks().forEach((t) => t.stop());
      screenCleanupRef.current?.();
      screenCleanupRef.current = null;
      pcRef.current?.close();
    };
  }, []);

  const unlockAudio = () => {
    setAutoplayBlocked(false);
    remoteAudioRef.current?.play().catch(() => {});
    remoteScreenRef.current?.play().catch(() => {});
  };

  const toggleMic = async () => {
    if (!rawStreamRef.current || rawStreamRef.current.getAudioTracks().length === 0) {
      try {
        const audio = await navigator.mediaDevices.getUserMedia({ audio: true });
        if (!rawStreamRef.current) {
          rawStreamRef.current = audio;
        } else {
          audio.getAudioTracks().forEach((t) => rawStreamRef.current!.addTrack(t));
        }
        const outbound = buildOutboundStream(rawStreamRef.current, selectedLensRef.current);
        localStreamRef.current = outbound;
        setLocalStreamState(outbound);
        setMicOn(true);
        await sendOffer();
      } catch {
        setNotice('Microphone permission was blocked.');
      }
      return;
    }
    const next = !micOn;
    rawStreamRef.current.getAudioTracks().forEach((t) => (t.enabled = next));
    localStreamRef.current?.getAudioTracks().forEach((t) => (t.enabled = next));
    setMicOn(next);
  };

  const toggleCam = async () => {
    if (!rawStreamRef.current || rawStreamRef.current.getVideoTracks().length === 0) {
      try {
        const vid = await navigator.mediaDevices.getUserMedia({ video: { facingMode } });
        const rawVideoTrack = vid.getVideoTracks()[0];
        if (!rawVideoTrack) return;
        if (!rawStreamRef.current) {
          rawStreamRef.current = vid;
        } else {
          rawStreamRef.current.addTrack(rawVideoTrack);
        }
        const outbound = buildOutboundStream(rawStreamRef.current, selectedLensRef.current);
        localStreamRef.current = outbound;
        setLocalStreamState(outbound);
        const outboundTrack = outbound.getVideoTracks()[0] || rawVideoTrack;
        setCamOn(true);
        const pc = pcRef.current;
        if (pc) {
          const existingVideoSender = pc.getSenders().find((s) => s.track?.kind === 'video');
          if (existingVideoSender) {
            await existingVideoSender.replaceTrack(outboundTrack);
          } else {
            pc.addTrack(outboundTrack, outbound);
            await sendOffer();
          }
        }
      } catch {
        setNotice('Camera unavailable or permission blocked.');
      }
      return;
    }
    const next = !camOn;
    rawStreamRef.current.getVideoTracks().forEach((t) => (t.enabled = next));
    localStreamRef.current?.getVideoTracks().forEach((t) => (t.enabled = next));
    if (!next) setLensMenuOpen(false);
    setCamOn(next);
  };

  const reverseCamera = async () => {
    if (!camOn) return;
    const nextFacing = facingMode === 'user' ? 'environment' : 'user';
    const currentVideoTrack = rawStreamRef.current?.getVideoTracks()[0];
    const currentDeviceId = currentVideoTrack?.getSettings?.().deviceId;

    const result = await acquireCameraStreamForFacing(nextFacing, currentDeviceId, () => {
      const oldTracks = rawStreamRef.current?.getVideoTracks() || [];
      oldTracks.forEach((t) => {
        rawStreamRef.current?.removeTrack(t);
        t.stop();
      });
    });

    if (!result) {
      setNotice('Only one camera is available on this device.');
      return;
    }

    const remainingOldTracks = (rawStreamRef.current?.getVideoTracks() || []).filter(
      (t) => t.id !== result.track.id
    );
    remainingOldTracks.forEach((t) => {
      rawStreamRef.current?.removeTrack(t);
      t.stop();
    });

    if (!rawStreamRef.current) {
      rawStreamRef.current = new MediaStream([result.track]);
    } else {
      rawStreamRef.current.addTrack(result.track);
    }
    const outbound = buildOutboundStream(rawStreamRef.current, selectedLensRef.current);
    localStreamRef.current = outbound;
    setLocalStreamState(outbound);
    setFacingMode(result.facing);

    const activeTrack = outbound.getVideoTracks()[0] || result.track;
    const pc = pcRef.current;
    if (pc) {
      const screenTrackIds = new Set(screenStreamRef.current?.getTracks().map((t) => t.id) || []);
      const sender = pc
        .getSenders()
        .find((s) => (s.track?.kind === 'video' && !screenTrackIds.has(s.track.id)) || !s.track);
      if (sender) {
        await sender.replaceTrack(activeTrack);
      } else {
        pc.addTrack(activeTrack, outbound);
        await sendOffer();
      }
    }
  };

  const selectLens = async (lens: LensId) => {
    setSelectedLens(lens);
    selectedLensRef.current = lens;
    if (!rawStreamRef.current || rawStreamRef.current.getVideoTracks().length === 0) {
      return;
    }
    const outbound = buildOutboundStream(rawStreamRef.current, lens);
    localStreamRef.current = outbound;
    setLocalStreamState(outbound);
    const activeTrack = outbound.getVideoTracks()[0] || null;
    const pc = pcRef.current;
    if (pc && activeTrack) {
      const screenTrackIds = new Set(screenStreamRef.current?.getTracks().map((t) => t.id) || []);
      const sender = pc
        .getSenders()
        .find((s) => s.track?.kind === 'video' && !screenTrackIds.has(s.track.id));
      if (sender) {
        await sender.replaceTrack(activeTrack).catch(() => {});
      }
    }
  };

  const stopScreenShare = async () => {
    if (screenStreamRef.current) {
      const ids = new Set(screenStreamRef.current.getTracks().map((t) => t.id));
      const pc = pcRef.current;
      if (pc) {
        for (const sender of pc.getSenders()) {
          if (sender.track && ids.has(sender.track.id)) {
            pc.removeTrack(sender);
          }
        }
      }
      screenStreamRef.current.getTracks().forEach((t) => t.stop());
      screenStreamRef.current = null;
    }
    screenCleanupRef.current?.();
    screenCleanupRef.current = null;
    setScreenSharing(false);
    if (pcRef.current) {
      await sendOffer();
    }
  };

  const attachScreenStream = async (display: MediaStream, cleanup?: () => void) => {
    screenCleanupRef.current?.();
    screenCleanupRef.current = cleanup || null;
    screenStreamRef.current = display;
    setScreenSharing(true);
    const vid = display.getVideoTracks()[0];
    if (vid) {
      vid.onended = () => {
        void stopScreenShare();
      };
    }
    const pc = ensurePc();
    display.getTracks().forEach((t) => pc.addTrack(t, display));
    await sendOffer();
  };

  const toggleScreen = async () => {
    if (screenSharing) {
      await stopScreenShare();
      return;
    }
    if (!canUseNativeScreenShare()) {
      setStageShareIssue('unsupported');
      setStageShareOpen(true);
      return;
    }
    try {
      const display = await requestNativeDisplayMedia();
      setStageShareIssue(null);
      await attachScreenStream(display);
    } catch (err) {
      setStageShareIssue(classifyScreenShareError(err));
      setStageShareOpen(true);
    }
  };

  const showRemoteVideo = Boolean(remoteCamStream && remoteHasVideo);
  const statusLabel =
    callState.status === 'ringing'
      ? callState.direction === 'incoming'
        ? `Incoming ${callState.mode} call`
        : 'Calling...'
      : connState === 'connected'
        ? formatDuration(elapsedSec)
        : connState === 'reconnecting'
          ? 'Reconnecting...'
          : 'Connecting...';

  const isIncomingRinging = callState.status === 'ringing' && callState.direction === 'incoming';
  const hasMiniVideo =
    !isIncomingRinging && Boolean(remoteScreenStream || showRemoteVideo || (camOn && localStreamState));

  const callNotificationBar =
    minimized && callBarHost
      ? createPortal(
          <div
            role="button"
            tabIndex={0}
            onClick={expandCall}
            onKeyDown={(e) => {
              if (e.key === 'Enter' || e.key === ' ') {
                e.preventDefault();
                expandCall();
              }
            }}
            aria-label={`Return to call with ${callState.peer.displayName}`}
            className="w-full h-11 px-3 sm:px-5 bg-gradient-to-r from-[#0C2B22] via-[#10382C] to-[#0C2B22] border-b border-emerald-400/35 text-white flex items-center justify-between gap-2 shadow-lg cursor-pointer select-none"
          >
            <div className="flex items-center gap-2.5 min-w-0">
              <span className="relative flex h-2.5 w-2.5 shrink-0">
                <span className="animate-ping absolute inline-flex h-full w-full rounded-full bg-emerald-400 opacity-75" />
                <span className="relative inline-flex rounded-full h-2.5 w-2.5 bg-emerald-400" />
              </span>
              <img
                src={callState.peer.photoUrl}
                alt={callState.peer.displayName}
                referrerPolicy="no-referrer"
                className="w-7 h-7 rounded-full object-cover ring-1 ring-emerald-300/60 shrink-0"
              />
              <div className="min-w-0 flex items-center gap-2">
                <span className="text-xs sm:text-sm font-bold truncate">
                  {callState.peer.displayName}
                </span>
                <span className="font-mono-tabular text-[11px] sm:text-xs font-semibold text-emerald-200 shrink-0">
                  {statusLabel}
                </span>
                <span className="hidden md:inline text-[11px] text-emerald-200/75 truncate">
                  · Tap to return to call
                </span>
              </div>
            </div>

            <div
              className="flex items-center gap-1.5 shrink-0"
              onClick={(e) => e.stopPropagation()}
            >
              {isIncomingRinging ? (
                <>
                  <button
                    type="button"
                    onClick={() =>
                      onAcceptIncoming({
                        callId: callState.callId,
                        fromUid: callState.peer.uid,
                        fromName: callState.peer.displayName,
                        fromPhoto: callState.peer.photoUrl,
                        mode: callState.mode,
                      })
                    }
                    aria-label="Accept call"
                    className="h-8 px-3 rounded-full bg-emerald-400 hover:bg-emerald-300 text-zinc-950 font-bold text-xs flex items-center gap-1 cursor-pointer"
                  >
                    <Phone className="w-3.5 h-3.5" />
                    <span>Accept</span>
                  </button>
                  <button
                    type="button"
                    onClick={() =>
                      onDeclineIncoming({
                        callId: callState.callId,
                        fromUid: callState.peer.uid,
                        fromName: callState.peer.displayName,
                        fromPhoto: callState.peer.photoUrl,
                        mode: callState.mode,
                      })
                    }
                    aria-label="Decline call"
                    className="h-8 px-2.5 rounded-full bg-rose-600 hover:bg-rose-500 text-white font-semibold text-xs flex items-center gap-1 cursor-pointer"
                  >
                    <PhoneOff className="w-3.5 h-3.5" />
                  </button>
                </>
              ) : (
                <>
                  {autoplayBlocked && (
                    <button
                      type="button"
                      onClick={unlockAudio}
                      className="h-8 px-2.5 rounded-full bg-amber-300 text-zinc-950 text-[11px] font-bold flex items-center gap-1 cursor-pointer"
                    >
                      <Volume2 className="w-3.5 h-3.5" />
                      <span className="hidden sm:inline">Audio</span>
                    </button>
                  )}
                  <button
                    type="button"
                    onClick={() => void toggleMic()}
                    aria-label={micOn ? 'Mute mic' : 'Unmute mic'}
                    className={`w-8 h-8 rounded-full flex items-center justify-center cursor-pointer ${
                      micOn
                        ? 'bg-white/15 hover:bg-white/25 text-white'
                        : 'bg-rose-600 text-white'
                    }`}
                  >
                    {micOn ? <Mic className="w-3.5 h-3.5" /> : <MicOff className="w-3.5 h-3.5" />}
                  </button>
                  <button
                    type="button"
                    onClick={expandCall}
                    aria-label="Expand call"
                    title="Return to call"
                    className="w-8 h-8 rounded-full bg-white/15 hover:bg-white/25 text-white flex items-center justify-center cursor-pointer"
                  >
                    <Maximize2 className="w-3.5 h-3.5" />
                  </button>
                  <button
                    type="button"
                    onClick={onEndCall}
                    aria-label="End call"
                    className="h-8 px-2.5 rounded-full bg-rose-600 hover:bg-rose-500 text-white font-semibold text-xs flex items-center gap-1 cursor-pointer"
                  >
                    <PhoneOff className="w-3.5 h-3.5" />
                    <span className="hidden sm:inline">End</span>
                  </button>
                </>
              )}
            </div>
          </div>,
          callBarHost
        )
      : null;

  return (
    <>
      <audio ref={remoteAudioRef} autoPlay playsInline className="hidden" />
      {callNotificationBar}

      {minimized && hasMiniVideo && (
        <div
          onClick={expandCall}
          role="button"
          tabIndex={0}
          onKeyDown={(e) => {
            if (e.key === 'Enter' || e.key === ' ') {
              e.preventDefault();
              expandCall();
            }
          }}
          aria-label="Expand minimized video call"
          className="fixed bottom-20 right-3 lg:bottom-5 lg:right-5 z-40 w-28 sm:w-36 aspect-[3/4] rounded-2xl overflow-hidden bg-[#13151C] border border-emerald-400/45 shadow-2xl cursor-pointer group"
        >
          <video
            ref={miniVideoRef}
            autoPlay
            playsInline
            muted
            className={`w-full h-full object-cover ${
              !remoteScreenStream && !showRemoteVideo && facingMode === 'user' ? '-scale-x-100' : ''
            }`}
          />
          <div className="absolute inset-x-0 bottom-0 p-1.5 bg-gradient-to-t from-black/80 via-black/40 to-transparent flex items-center justify-between gap-1">
            <span className="text-[10px] font-semibold text-white truncate">
              {callState.peer.displayName}
            </span>
            <Maximize2 className="w-3 h-3 text-emerald-300 shrink-0" />
          </div>
        </div>
      )}

      {isIncomingRinging ? (
        <div
          onPointerDownCapture={() => ensureOverlayHistoryActivated('call', callState.callId)}
          className={
            minimized
              ? 'hidden'
              : 'fixed inset-0 z-50 bg-black/85 backdrop-blur-md flex items-center justify-center p-4'
          }
        >
          <div className="max-w-sm w-full bg-[#13151C] border border-white/10 rounded-3xl p-7 text-center space-y-5 relative">
            <button
              type="button"
              onClick={minimizeCall}
              aria-label="Back and minimize incoming call"
              title="Minimize to notification bar"
              className="absolute top-4 left-4 w-9 h-9 rounded-full bg-white/10 hover:bg-white/20 text-zinc-200 flex items-center justify-center cursor-pointer"
            >
              <ArrowLeft className="w-4 h-4" />
            </button>
            <button
              type="button"
              onClick={minimizeCall}
              aria-label="Minimize incoming call"
              className="absolute top-4 right-4 w-9 h-9 rounded-full bg-white/10 hover:bg-white/20 text-zinc-200 flex items-center justify-center cursor-pointer"
            >
              <Minimize2 className="w-4 h-4" />
            </button>
            <img
              src={callState.peer.photoUrl}
              alt={callState.peer.displayName}
              referrerPolicy="no-referrer"
              className="w-24 h-24 rounded-full object-cover mx-auto ring-4 ring-violet-500/40"
            />
            <div className="space-y-1">
              <h3 className="font-display text-2xl font-bold text-white">
                {callState.peer.displayName}
              </h3>
              <p className="text-sm text-zinc-400">
                Incoming {callState.mode === 'video' ? 'video' : 'audio'} call...
              </p>
            </div>
            <div className="flex items-center justify-center gap-5 pt-2">
              <button
                type="button"
                onClick={() =>
                  onDeclineIncoming({
                    callId: callState.callId,
                    fromUid: callState.peer.uid,
                    fromName: callState.peer.displayName,
                    fromPhoto: callState.peer.photoUrl,
                    mode: callState.mode,
                  })
                }
                aria-label="Decline call"
                className="w-14 h-14 rounded-full bg-rose-600 hover:bg-rose-500 text-white flex items-center justify-center cursor-pointer"
              >
                <PhoneOff className="w-6 h-6" />
              </button>
              <button
                type="button"
                onClick={() => {
                  requestNotifOnce();
                  ensureOverlayHistoryActivated('call', callState.callId);
                  onAcceptIncoming({
                    callId: callState.callId,
                    fromUid: callState.peer.uid,
                    fromName: callState.peer.displayName,
                    fromPhoto: callState.peer.photoUrl,
                    mode: callState.mode,
                  });
                }}
                aria-label="Accept call"
                className="w-14 h-14 rounded-full bg-emerald-500 hover:bg-emerald-400 text-zinc-950 flex items-center justify-center cursor-pointer"
              >
                <Phone className="w-6 h-6" />
              </button>
            </div>
          </div>
        </div>
      ) : (
        <div
          onPointerDownCapture={() => ensureOverlayHistoryActivated('call', callState.callId)}
          className={
            minimized
              ? 'hidden'
              : 'fixed inset-0 z-50 h-[100dvh] w-screen bg-[#090A0F] flex flex-col overflow-hidden'
          }
        >
          <div className="flex-1 min-h-0 relative flex items-center justify-center p-3 sm:p-5">
            {remoteScreenStream ? (
              <div className="w-full h-full max-w-5xl rounded-3xl overflow-hidden bg-black border border-white/10 relative">
                <video
                  ref={remoteScreenRef}
                  autoPlay
                  playsInline
                  className="w-full h-full object-contain bg-black"
                />
                {showRemoteVideo && (
                  <video
                    ref={remoteVideoRef}
                    autoPlay
                    playsInline
                    muted
                    className="absolute top-4 right-4 w-28 sm:w-36 aspect-[3/4] rounded-2xl object-cover border border-white/20 shadow-xl"
                  />
                )}
              </div>
            ) : (
              <div className="w-full h-full max-w-4xl rounded-3xl overflow-hidden bg-[#13151C] border border-white/10 relative flex items-center justify-center">
                <video
                  ref={remoteVideoRef}
                  autoPlay
                  playsInline
                  muted
                  className={`w-full h-full object-cover ${showRemoteVideo ? 'block' : 'hidden'}`}
                />

                {!showRemoteVideo && (
                  <div className="flex flex-col items-center justify-center text-center gap-4 px-6">
                    <div className="relative">
                      <img
                        src={callState.peer.photoUrl}
                        alt={callState.peer.displayName}
                        referrerPolicy="no-referrer"
                        className={`w-28 h-28 sm:w-36 sm:h-36 rounded-full object-cover ring-4 ${
                          connState === 'connected' ? 'ring-emerald-400/50' : 'ring-violet-500/40'
                        }`}
                      />
                    </div>
                    <div>
                      <h3 className="font-display text-2xl font-bold text-white">
                        {callState.peer.displayName}
                      </h3>
                      <p className="text-sm text-zinc-400 mt-1">{statusLabel}</p>
                    </div>
                  </div>
                )}
              </div>
            )}

            <div className="absolute top-5 left-5 right-5 flex items-center justify-between gap-2 z-20 pointer-events-none">
              <div className="flex items-center gap-2 pointer-events-auto min-w-0">
                <button
                  type="button"
                  onClick={minimizeCall}
                  aria-label="Back to app and minimize call"
                  title="Minimize call to notification bar"
                  className="w-9 h-9 rounded-full bg-black/65 hover:bg-black/80 backdrop-blur-md border border-white/15 text-white flex items-center justify-center cursor-pointer shrink-0"
                >
                  <ArrowLeft className="w-4 h-4" />
                </button>
                <div className="px-4 py-2 rounded-full bg-black/65 backdrop-blur-md text-white text-xs sm:text-sm font-semibold truncate">
                  {callState.peer.displayName} · {statusLabel}
                </div>
                {autoplayBlocked && (
                  <button
                    type="button"
                    onClick={unlockAudio}
                    className="px-3.5 py-2 rounded-full bg-amber-300 text-zinc-950 text-xs font-bold flex items-center gap-1.5 cursor-pointer shrink-0"
                  >
                    <Volume2 className="w-3.5 h-3.5" />
                    <span>Tap for Sound</span>
                  </button>
                )}
              </div>

              <button
                type="button"
                onClick={minimizeCall}
                aria-label="Minimize call to notification bar"
                className="pointer-events-auto h-9 px-3.5 rounded-full bg-black/65 hover:bg-black/80 backdrop-blur-md border border-white/15 text-white text-xs font-semibold flex items-center gap-1.5 cursor-pointer shrink-0"
              >
                <Minimize2 className="w-3.5 h-3.5" />
                <span>Minimize</span>
              </button>
            </div>

            {notice && (
              <div className="absolute top-16 left-5 right-5 sm:right-auto sm:max-w-sm z-20 px-3.5 py-2 rounded-2xl bg-black/75 backdrop-blur-md text-xs text-zinc-200 flex items-center justify-between gap-2">
                <span>{notice}</span>
                <button
                  type="button"
                  onClick={() => setNotice(null)}
                  className="text-zinc-400 hover:text-white cursor-pointer"
                >
                  <X className="w-3.5 h-3.5" />
                </button>
              </div>
            )}

            {camOn && lensMenuOpen && (
              <div className="absolute bottom-24 left-1/2 -translate-x-1/2 z-30 w-[94vw] max-w-md p-3 rounded-3xl bg-[#13151E]/95 backdrop-blur-xl border border-white/15 shadow-2xl space-y-2">
                <div className="flex items-center justify-between px-1">
                  <span className="text-xs font-bold text-white flex items-center gap-1.5">
                    <Sparkles className="w-3.5 h-3.5 text-amber-300" />
                    <span>Camera Filters</span>
                  </span>
                  <button
                    type="button"
                    onClick={() => setLensMenuOpen(false)}
                    className="w-6 h-6 rounded-full bg-white/10 text-zinc-300 flex items-center justify-center cursor-pointer"
                  >
                    <X className="w-3.5 h-3.5" />
                  </button>
                </div>
                <div className="flex items-center gap-2 overflow-x-auto no-scrollbar pb-0.5">
                  {LENS_OPTIONS.map((lens) => {
                    const active = selectedLens === lens.id;
                    return (
                      <button
                        key={lens.id}
                        type="button"
                        onClick={() => void selectLens(lens.id)}
                        className={`shrink-0 min-h-[40px] px-3 py-1 rounded-2xl text-xs font-semibold flex items-center gap-1.5 border transition-colors cursor-pointer ${
                          active
                            ? 'bg-white text-zinc-950 border-white'
                            : 'bg-[#1A1D28] text-zinc-200 border-white/10 hover:bg-[#242838]'
                        }`}
                      >
                        <span className="text-sm leading-none">{lens.emoji}</span>
                        <span className="flex flex-col items-start leading-tight text-left">
                          <span>{lens.label}</span>
                          {lens.subtitle && (
                            <span
                              className={`text-[9px] font-medium ${
                                active ? 'text-zinc-600' : 'text-zinc-400'
                              }`}
                            >
                              {lens.subtitle}
                            </span>
                          )}
                        </span>
                      </button>
                    );
                  })}
                </div>
              </div>
            )}

            {camOn && localStreamState && (
              <video
                ref={localVideoRef}
                autoPlay
                playsInline
                muted
                className={`absolute bottom-5 right-5 w-28 sm:w-40 aspect-[3/4] rounded-2xl object-cover bg-[#1A1D26] border border-white/20 shadow-2xl ${
                  facingMode === 'user' ? '-scale-x-100' : ''
                }`}
              />
            )}
          </div>

          <div className="h-20 border-t border-white/10 bg-[#10121A] flex items-center justify-center gap-2.5 sm:gap-4 px-4 shrink-0">
            <button
              type="button"
              onClick={() => void toggleMic()}
              aria-label={micOn ? 'Mute mic' : 'Unmute mic'}
              className={`w-12 h-12 rounded-full flex items-center justify-center cursor-pointer ${
                micOn ? 'bg-[#1D202C] text-white' : 'bg-rose-600 text-white'
              }`}
            >
              {micOn ? <Mic className="w-5 h-5" /> : <MicOff className="w-5 h-5" />}
            </button>

            <button
              type="button"
              onClick={() => void toggleCam()}
              aria-label={camOn ? 'Turn camera off' : 'Turn camera on'}
              className={`w-12 h-12 rounded-full flex items-center justify-center cursor-pointer ${
                camOn ? 'bg-[#1D202C] text-white' : 'bg-[#171922] text-zinc-400'
              }`}
            >
              {camOn ? <Video className="w-5 h-5" /> : <VideoOff className="w-5 h-5" />}
            </button>

            {camOn && (
              <button
                type="button"
                onClick={() => void reverseCamera()}
                aria-label="Reverse camera"
                className="w-12 h-12 rounded-full bg-[#1D202C] text-white flex items-center justify-center cursor-pointer"
              >
                <RefreshCw className="w-5 h-5" />
              </button>
            )}

            {camOn && (
              <button
                type="button"
                onClick={() => setLensMenuOpen((v) => !v)}
                aria-label="Camera filters"
                title="Filters (Elegance by K Tanay)"
                className={`w-12 h-12 rounded-full flex items-center justify-center cursor-pointer ${
                  lensMenuOpen || selectedLens !== 'none'
                    ? 'bg-white text-zinc-950'
                    : 'bg-[#1D202C] text-white'
                }`}
              >
                <Sparkles className="w-5 h-5" />
              </button>
            )}

            <button
              type="button"
              onClick={() => void toggleScreen()}
              aria-label={screenSharing ? 'Stop screen share' : 'Share screen'}
              className={`w-12 h-12 rounded-full flex items-center justify-center cursor-pointer ${
                screenSharing ? 'bg-emerald-500 text-zinc-950' : 'bg-[#1D202C] text-white'
              }`}
            >
              {screenSharing ? <MonitorOff className="w-5 h-5" /> : <MonitorUp className="w-5 h-5" />}
            </button>

            <button
              type="button"
              onClick={onEndCall}
              className="h-12 px-6 rounded-full bg-rose-600 hover:bg-rose-500 text-white font-semibold text-sm flex items-center gap-2 cursor-pointer"
            >
              <PhoneOff className="w-4 h-4" />
              <span>End</span>
            </button>
          </div>

          <StageShareModal
            open={stageShareOpen}
            initialIssue={stageShareIssue}
            onClose={() => setStageShareOpen(false)}
            onStartStream={(res: StageShareResult) => {
              setStageShareIssue(null);
              void attachScreenStream(res.stream, res.cleanup);
              setNotice(`Sharing ${res.label}`);
            }}
          />
        </div>
      )}
    </>
  );
};
