import React, { useEffect, useRef, useState } from 'react';
import {
  Mic,
  MicOff,
  MonitorOff,
  MonitorUp,
  Phone,
  PhoneOff,
  RefreshCw,
  Video,
  VideoOff,
  Volume2,
  X,
} from 'lucide-react';
import { acquireCameraStreamForFacing } from '../lib/camera';
import { IncomingCallInfo, PublicProfile, RtcSignalMessage } from '../types';
import {
  canUseNativeScreenShare,
  requestNativeDisplayMedia,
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
  onAcceptIncoming,
  onDeclineIncoming,
  onEndCall,
  onSendRtcSignal,
  registerDirectRtcHandler,
}) => {
  const [micOn, setMicOn] = useState(true);
  const [camOn, setCamOn] = useState(callState.mode === 'video');
  const [facingMode, setFacingMode] = useState<'user' | 'environment'>('user');
  const [screenSharing, setScreenSharing] = useState(false);
  const [stageShareOpen, setStageShareOpen] = useState(false);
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

  const pcRef = useRef<RTCPeerConnection | null>(null);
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
        localStreamRef.current = stream;
        setLocalStreamState(stream);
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
    return () => {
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
    if (!localStreamRef.current || localStreamRef.current.getAudioTracks().length === 0) {
      try {
        const audio = await navigator.mediaDevices.getUserMedia({ audio: true });
        if (!localStreamRef.current) {
          localStreamRef.current = audio;
          setLocalStreamState(audio);
        } else {
          audio.getAudioTracks().forEach((t) => localStreamRef.current!.addTrack(t));
          setLocalStreamState(new MediaStream(localStreamRef.current.getTracks()));
        }
        setMicOn(true);
        await sendOffer();
      } catch {
        setNotice('Microphone permission was blocked.');
      }
      return;
    }
    const next = !micOn;
    localStreamRef.current.getAudioTracks().forEach((t) => (t.enabled = next));
    setMicOn(next);
  };

  const toggleCam = async () => {
    if (!localStreamRef.current || localStreamRef.current.getVideoTracks().length === 0) {
      try {
        const vid = await navigator.mediaDevices.getUserMedia({ video: { facingMode } });
        const videoTrack = vid.getVideoTracks()[0];
        if (!videoTrack) return;
        if (!localStreamRef.current) {
          localStreamRef.current = vid;
          setLocalStreamState(vid);
        } else {
          localStreamRef.current.addTrack(videoTrack);
          setLocalStreamState(new MediaStream(localStreamRef.current.getTracks()));
        }
        setCamOn(true);
        const pc = pcRef.current;
        if (pc) {
          const existingVideoSender = pc.getSenders().find((s) => s.track?.kind === 'video');
          if (existingVideoSender) {
            await existingVideoSender.replaceTrack(videoTrack);
          } else {
            pc.addTrack(videoTrack, localStreamRef.current);
            await sendOffer();
          }
        }
      } catch {
        setNotice('Camera unavailable or permission blocked.');
      }
      return;
    }
    const next = !camOn;
    localStreamRef.current.getVideoTracks().forEach((t) => (t.enabled = next));
    setCamOn(next);
  };

  const reverseCamera = async () => {
    if (!camOn) return;
    const nextFacing = facingMode === 'user' ? 'environment' : 'user';
    const currentVideoTrack = localStreamRef.current?.getVideoTracks()[0];
    const currentDeviceId = currentVideoTrack?.getSettings?.().deviceId;

    const result = await acquireCameraStreamForFacing(nextFacing, currentDeviceId, () => {
      const oldTracks = localStreamRef.current?.getVideoTracks() || [];
      oldTracks.forEach((t) => {
        localStreamRef.current?.removeTrack(t);
        t.stop();
      });
    });

    if (!result) {
      setNotice('Only one camera is available on this device.');
      return;
    }

    const remainingOldTracks = (localStreamRef.current?.getVideoTracks() || []).filter(
      (t) => t.id !== result.track.id
    );
    remainingOldTracks.forEach((t) => {
      localStreamRef.current?.removeTrack(t);
      t.stop();
    });

    if (!localStreamRef.current) {
      localStreamRef.current = new MediaStream([result.track]);
    } else {
      localStreamRef.current.addTrack(result.track);
    }
    setLocalStreamState(new MediaStream(localStreamRef.current.getTracks()));
    setFacingMode(result.facing);

    const pc = pcRef.current;
    if (pc) {
      const sender = pc
        .getSenders()
        .find((s) => s.track?.kind === 'video' || !s.track);
      if (sender) {
        await sender.replaceTrack(result.track);
      } else {
        pc.addTrack(result.track, localStreamRef.current);
        await sendOffer();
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
      setStageShareOpen(true);
      return;
    }
    try {
      const display = await requestNativeDisplayMedia();
      await attachScreenStream(display);
    } catch (err) {
      const name = (err as { name?: string })?.name;
      let isEmbedded = false;
      try {
        isEmbedded = window.self !== window.top;
      } catch {
        isEmbedded = true;
      }
      if (
        name === 'NotSupportedError' ||
        name === 'TypeError' ||
        name === 'OverconstrainedError' ||
        name === 'InvalidStateError' ||
        (isEmbedded && name === 'NotAllowedError')
      ) {
        setStageShareOpen(true);
      } else {
        setNotice('Screen share cancelled.');
      }
    }
  };

  if (callState.status === 'ringing' && callState.direction === 'incoming') {
    return (
      <div className="fixed inset-0 z-50 bg-black/85 backdrop-blur-md flex items-center justify-center p-4">
        <div className="max-w-sm w-full bg-[#13151C] border border-white/10 rounded-3xl p-7 text-center space-y-5">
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
              className="w-14 h-14 rounded-full bg-emerald-500 hover:bg-emerald-400 text-zinc-950 flex items-center justify-center cursor-pointer"
            >
              <Phone className="w-6 h-6" />
            </button>
          </div>
        </div>
      </div>
    );
  }

  const showRemoteVideo = Boolean(remoteCamStream && remoteHasVideo);
  const statusLabel =
    callState.status === 'ringing'
      ? 'Calling...'
      : connState === 'connected'
        ? formatDuration(elapsedSec)
        : connState === 'reconnecting'
          ? 'Reconnecting...'
          : 'Connecting...';

  return (
    <div className="fixed inset-0 z-50 h-[100dvh] w-screen bg-[#090A0F] flex flex-col overflow-hidden">
      <audio ref={remoteAudioRef} autoPlay playsInline className="hidden" />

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

        <div className="absolute top-5 left-5 flex items-center gap-2 z-20">
          <div className="px-4 py-2 rounded-full bg-black/65 backdrop-blur-md text-white text-xs sm:text-sm font-semibold">
            {callState.peer.displayName} · {statusLabel}
          </div>
          {autoplayBlocked && (
            <button
              type="button"
              onClick={unlockAudio}
              className="px-3.5 py-2 rounded-full bg-amber-300 text-zinc-950 text-xs font-bold flex items-center gap-1.5 cursor-pointer"
            >
              <Volume2 className="w-3.5 h-3.5" />
              <span>Tap for Sound</span>
            </button>
          )}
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

      <div className="h-20 border-t border-white/10 bg-[#10121A] flex items-center justify-center gap-3 sm:gap-4 px-4 shrink-0">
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
        onClose={() => setStageShareOpen(false)}
        onStartStream={(res: StageShareResult) => {
          void attachScreenStream(res.stream, res.cleanup);
          setNotice(`Sharing ${res.label}`);
        }}
      />
    </div>
  );
};
