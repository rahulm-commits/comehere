import React, { useEffect, useRef, useState } from 'react';
import {
  ArrowLeft,
  Flag,
  Image as ImageIcon,
  Mic,
  Pause,
  Phone,
  Play,
  Send,
  Sparkles,
  Square,
  Trash2,
  Video,
  Zap,
} from 'lucide-react';
import {
  addDoc,
  collection,
  doc,
  onSnapshot,
  query,
  serverTimestamp,
  updateDoc,
  where,
} from 'firebase/firestore';
import {
  compressImageFileToDataUrl,
  db,
  handleFirestoreError,
  OperationType,
} from '../lib/firebase';
import {
  ConversationRecord,
  MessageRecord,
  PublicProfile,
  ReactionRecord,
} from '../types';

const MAX_VOICE_SECONDS = 60;
const MAX_MEDIA_DATAURL_CHARS = 340000;

function formatClock(totalSeconds: number): string {
  if (!Number.isFinite(totalSeconds) || totalSeconds < 0) return '0:00';
  const secs = Math.floor(totalSeconds);
  const m = Math.floor(secs / 60);
  const s = secs % 60;
  return `${m}:${String(s).padStart(2, '0')}`;
}

function isAudioMediaUrl(url?: string): boolean {
  return Boolean(url && url.startsWith('data:audio/'));
}

function pickAudioMimeType(): string {
  if (typeof MediaRecorder === 'undefined' || typeof MediaRecorder.isTypeSupported !== 'function') {
    return '';
  }
  const candidates = [
    'audio/webm;codecs=opus',
    'audio/webm',
    'audio/mp4',
    'audio/ogg;codecs=opus',
    'audio/ogg',
  ];
  for (const mime of candidates) {
    if (MediaRecorder.isTypeSupported(mime)) return mime;
  }
  return '';
}

function blobToDataUrl(blob: Blob): Promise<string> {
  return new Promise((resolve, reject) => {
    const reader = new FileReader();
    reader.onload = () => {
      if (typeof reader.result === 'string') {
        resolve(reader.result);
      } else {
        reject(new Error('Failed to encode audio recording'));
      }
    };
    reader.onerror = () => reject(reader.error || new Error('Audio read error'));
    reader.readAsDataURL(blob);
  });
}

const VoiceMessagePlayer: React.FC<{ src: string; isMine: boolean }> = ({ src, isMine }) => {
  const audioRef = useRef<HTMLAudioElement | null>(null);
  const [playing, setPlaying] = useState(false);
  const [currentTime, setCurrentTime] = useState(0);
  const [duration, setDuration] = useState(0);

  useEffect(() => {
    setPlaying(false);
    setCurrentTime(0);
    setDuration(0);
  }, [src]);

  const togglePlay = () => {
    const el = audioRef.current;
    if (!el) return;
    if (playing) {
      el.pause();
      setPlaying(false);
    } else {
      el.play()
        .then(() => setPlaying(true))
        .catch(() => setPlaying(false));
    }
  };

  const handleSeek = (e: React.ChangeEvent<HTMLInputElement>) => {
    const el = audioRef.current;
    const next = Number(e.target.value);
    if (!el || !Number.isFinite(next)) return;
    el.currentTime = next;
    setCurrentTime(next);
  };

  const safeDuration = Number.isFinite(duration) && duration > 0 ? duration : 0;
  const displayTime = playing || currentTime > 0 ? formatClock(currentTime) : formatClock(safeDuration);

  return (
    <div className="flex items-center gap-2.5 min-w-[195px] sm:min-w-[230px] py-0.5">
      <audio
        ref={audioRef}
        src={src}
        preload="metadata"
        onLoadedMetadata={(e) => {
          const d = e.currentTarget.duration;
          if (Number.isFinite(d) && d > 0) setDuration(d);
        }}
        onDurationChange={(e) => {
          const d = e.currentTarget.duration;
          if (Number.isFinite(d) && d > 0) setDuration(d);
        }}
        onTimeUpdate={(e) => {
          setCurrentTime(e.currentTarget.currentTime);
        }}
        onEnded={() => {
          setPlaying(false);
          setCurrentTime(0);
        }}
      />

      <button
        type="button"
        onClick={togglePlay}
        aria-label={playing ? 'Pause voice message' : 'Play voice message'}
        className={`w-9 h-9 rounded-full flex items-center justify-center shrink-0 cursor-pointer transition-colors ${
          isMine
            ? 'bg-white text-violet-700 hover:bg-zinc-100'
            : 'bg-violet-500 text-white hover:bg-violet-400'
        }`}
      >
        {playing ? <Pause className="w-4 h-4" /> : <Play className="w-4 h-4 ml-0.5" />}
      </button>

      <div className="flex-1 min-w-0 space-y-1">
        <input
          type="range"
          min={0}
          max={safeDuration || 1}
          step={0.1}
          value={safeDuration ? Math.min(currentTime, safeDuration) : 0}
          disabled={!safeDuration}
          onChange={handleSeek}
          aria-label="Voice message position"
          className={`w-full h-1.5 rounded-full appearance-none cursor-pointer ${
            isMine ? 'bg-white/30 accent-white' : 'bg-white/15 accent-violet-400'
          }`}
        />
        <div className="flex items-center justify-between text-[11px] font-mono-tabular opacity-85">
          <span>{isAudioMediaUrl(src) ? 'Voice message' : 'Audio'}</span>
          <span>{displayTime}</span>
        </div>
      </div>
    </div>
  );
};

interface ChatViewProps {
  currentUser: PublicProfile;
  conversations: ConversationRecord[];
  friendsProfiles: PublicProfile[];
  allKnownProfiles: Map<string, PublicProfile>;
  onlineUids: string[];
  pendingReactions: ReactionRecord[];
  selectedConversationId: string | null;
  unreadConversationIds?: Set<string>;
  onSelectConversation: (id: string | null) => void;
  onGoToReactions: () => void;
  onBoostProfile: () => Promise<void>;
  onStartDirectCall: (peer: PublicProfile, mode: 'video' | 'audio') => void;
  onOpenConversationWith: (peer: PublicProfile) => Promise<void>;
  onReportConversation?: (
    targetUid: string,
    conversationId: string,
    summary: string,
    reason: string
  ) => Promise<void>;
}

export const ChatView: React.FC<ChatViewProps> = ({
  currentUser,
  conversations,
  friendsProfiles,
  allKnownProfiles,
  onlineUids,
  pendingReactions,
  selectedConversationId,
  unreadConversationIds,
  onSelectConversation,
  onGoToReactions,
  onBoostProfile,
  onStartDirectCall,
  onOpenConversationWith,
  onReportConversation,
}) => {
  const [messages, setMessages] = useState<MessageRecord[]>([]);
  const [text, setText] = useState('');
  const [sending, setSending] = useState(false);
  const [sendError, setSendError] = useState<string | null>(null);
  const [boosting, setBoosting] = useState(false);
  const [reportMenuOpen, setReportMenuOpen] = useState(false);
  const [reportSent, setReportSent] = useState(false);
  const [voiceState, setVoiceState] = useState<'idle' | 'recording' | 'preview'>('idle');
  const [voiceSeconds, setVoiceSeconds] = useState(0);
  const [recordedBlob, setRecordedBlob] = useState<Blob | null>(null);
  const [recordedPreviewUrl, setRecordedPreviewUrl] = useState<string | null>(null);
  const [previewPlaying, setPreviewPlaying] = useState(false);
  const bottomRef = useRef<HTMLDivElement | null>(null);
  const recorderRef = useRef<MediaRecorder | null>(null);
  const recorderStreamRef = useRef<MediaStream | null>(null);
  const voiceChunksRef = useRef<Blob[]>([]);
  const voiceTimerRef = useRef<ReturnType<typeof setInterval> | null>(null);
  const voiceActionRef = useRef<'preview' | 'send' | 'discard'>('preview');
  const previewAudioRef = useRef<HTMLAudioElement | null>(null);

  const selectedConvo =
    conversations.find((c) => c.id === selectedConversationId) || null;
  const peerUid = selectedConvo
    ? selectedConvo.participants.find((id) => id !== currentUser.uid) || ''
    : '';
  const peerProfile = peerUid ? allKnownProfiles.get(peerUid) || null : null;

  useEffect(() => {
    if (!selectedConvo) {
      setMessages([]);
      return;
    }

    const msgPath = `conversations/${selectedConvo.id}/messages`;
    const q = query(
      collection(db, 'conversations', selectedConvo.id, 'messages'),
      where('participants', 'array-contains', currentUser.uid)
    );

    const unsub = onSnapshot(
      q,
      (snap) => {
        const list: MessageRecord[] = snap.docs
          .map((d) => ({
            id: d.id,
            ...(d.data() as Omit<MessageRecord, 'id'>),
          }))
          .sort((a, b) => {
            const aSec = (a.createdAt as { seconds?: number } | null)?.seconds ?? Number.MAX_SAFE_INTEGER;
            const bSec = (b.createdAt as { seconds?: number } | null)?.seconds ?? Number.MAX_SAFE_INTEGER;
            return aSec - bSec;
          });
        setMessages(list);
        setTimeout(() => bottomRef.current?.scrollIntoView({ behavior: 'smooth' }), 60);
      },
      (err) => handleFirestoreError(err, OperationType.LIST, msgPath)
    );

    return () => unsub();
  }, [selectedConvo?.id, currentUser.uid]);

  const cleanupVoiceSession = () => {
    if (voiceTimerRef.current) {
      clearInterval(voiceTimerRef.current);
      voiceTimerRef.current = null;
    }
    if (recorderRef.current && recorderRef.current.state !== 'inactive') {
      voiceActionRef.current = 'discard';
      try {
        recorderRef.current.stop();
      } catch {
        // ignore
      }
    }
    recorderRef.current = null;
    recorderStreamRef.current?.getTracks().forEach((t) => t.stop());
    recorderStreamRef.current = null;
    if (previewAudioRef.current) {
      previewAudioRef.current.pause();
    }
    if (recordedPreviewUrl) {
      URL.revokeObjectURL(recordedPreviewUrl);
    }
    setRecordedPreviewUrl(null);
    setRecordedBlob(null);
    setPreviewPlaying(false);
    setVoiceSeconds(0);
    setVoiceState('idle');
  };

  useEffect(() => {
    cleanupVoiceSession();
  }, [selectedConvo?.id]);

  useEffect(() => {
    return () => {
      if (voiceTimerRef.current) clearInterval(voiceTimerRef.current);
      if (recorderRef.current && recorderRef.current.state !== 'inactive') {
        try {
          recorderRef.current.stop();
        } catch {
          // ignore
        }
      }
      recorderStreamRef.current?.getTracks().forEach((t) => t.stop());
    };
  }, []);

  const sendMessage = async (payloadText: string, mediaUrl = '', customLastMessage?: string) => {
    if (!selectedConvo) return;
    const cleanText = payloadText.trim().slice(0, 1000);
    if (!cleanText && !mediaUrl) return;
    if (mediaUrl.length > MAX_MEDIA_DATAURL_CHARS) {
      setSendError('Attachment is too large. Please keep voice clips under 60 seconds.');
      return;
    }

    setSending(true);
    setSendError(null);
    try {
      await addDoc(collection(db, 'conversations', selectedConvo.id, 'messages'), {
        conversationId: selectedConvo.id,
        participants: selectedConvo.participants,
        senderId: currentUser.uid,
        text: cleanText,
        mediaUrl,
        createdAt: serverTimestamp(),
      });

      const lastLabel =
        customLastMessage ||
        cleanText ||
        (isAudioMediaUrl(mediaUrl) ? 'Voice message' : 'Sent a photo');

      await updateDoc(doc(db, 'conversations', selectedConvo.id), {
        lastMessage: lastLabel,
        lastSenderId: currentUser.uid,
        updatedAt: serverTimestamp(),
      });
      setText('');
    } catch (err) {
      setSendError('Could not send message. Please check your connection.');
      handleFirestoreError(
        err,
        OperationType.WRITE,
        `conversations/${selectedConvo.id}/messages`
      );
    } finally {
      setSending(false);
    }
  };

  const handlePhotoUpload = async (e: React.ChangeEvent<HTMLInputElement>) => {
    const file = e.target.files?.[0];
    if (!file) return;
    const compressed = await compressImageFileToDataUrl(file);
    await sendMessage('', compressed, 'Sent a photo');
  };

  const sendAudioBlob = async (blob: Blob) => {
    try {
      const dataUrl = await blobToDataUrl(blob);
      if (dataUrl.length > MAX_MEDIA_DATAURL_CHARS) {
        setSendError('Voice message is too large. Please record a shorter clip.');
        return;
      }
      await sendMessage('', dataUrl, 'Voice message');
    } catch {
      setSendError('Could not encode voice message. Please try again.');
    }
  };

  const startVoiceRecording = async () => {
    if (sending || voiceState === 'recording') return;
    setSendError(null);
    if (
      typeof navigator === 'undefined' ||
      !navigator.mediaDevices?.getUserMedia ||
      typeof MediaRecorder === 'undefined'
    ) {
      setSendError('Audio recording is not supported in this browser.');
      return;
    }

    try {
      const stream = await navigator.mediaDevices.getUserMedia({ audio: true });
      recorderStreamRef.current = stream;
      const mimeType = pickAudioMimeType();
      const recorder = new MediaRecorder(stream, {
        ...(mimeType ? { mimeType } : {}),
        audioBitsPerSecond: 16000,
      });

      voiceChunksRef.current = [];
      voiceActionRef.current = 'preview';

      recorder.ondataavailable = (ev) => {
        if (ev.data && ev.data.size > 0) {
          voiceChunksRef.current.push(ev.data);
        }
      };

      recorder.onstop = () => {
        if (voiceTimerRef.current) {
          clearInterval(voiceTimerRef.current);
          voiceTimerRef.current = null;
        }
        stream.getTracks().forEach((t) => t.stop());
        if (recorderStreamRef.current === stream) {
          recorderStreamRef.current = null;
        }
        recorderRef.current = null;

        const action = voiceActionRef.current;
        const chunks = voiceChunksRef.current;
        voiceChunksRef.current = [];

        if (action === 'discard' || chunks.length === 0) {
          setRecordedBlob(null);
          setVoiceSeconds(0);
          setVoiceState('idle');
          return;
        }

        const outType = recorder.mimeType || mimeType || 'audio/webm';
        const blob = new Blob(chunks, { type: outType });

        if (action === 'send') {
          setVoiceSeconds(0);
          setVoiceState('idle');
          void sendAudioBlob(blob);
          return;
        }

        if (recordedPreviewUrl) {
          URL.revokeObjectURL(recordedPreviewUrl);
        }
        const url = URL.createObjectURL(blob);
        setRecordedBlob(blob);
        setRecordedPreviewUrl(url);
        setVoiceState('preview');
      };

      recorderRef.current = recorder;
      recorder.start(250);
      setVoiceSeconds(0);
      setVoiceState('recording');

      const startedAt = Date.now();
      voiceTimerRef.current = setInterval(() => {
        const elapsed = Math.floor((Date.now() - startedAt) / 1000);
        setVoiceSeconds(elapsed);
        if (elapsed >= MAX_VOICE_SECONDS && recorder.state === 'recording') {
          voiceActionRef.current = 'preview';
          recorder.stop();
        }
      }, 250);
    } catch {
      setSendError('Microphone permission was blocked. Allow mic access to send voice messages.');
    }
  };

  const stopVoiceRecording = (nextAction: 'preview' | 'send' | 'discard') => {
    voiceActionRef.current = nextAction;
    if (recorderRef.current && recorderRef.current.state !== 'inactive') {
      recorderRef.current.stop();
    } else if (nextAction === 'discard') {
      cleanupVoiceSession();
    }
  };

  const handleSendRecordedPreview = async () => {
    if (!recordedBlob || sending) return;
    const blob = recordedBlob;
    cleanupVoiceSession();
    await sendAudioBlob(blob);
  };

  const handleBoost = async () => {
    setBoosting(true);
    try {
      await onBoostProfile();
    } finally {
      setBoosting(false);
    }
  };

  const formatTimestamp = (ts: unknown) => {
    if (!ts || typeof ts !== 'object') return 'Now';
    const maybeSeconds = (ts as { seconds?: number }).seconds;
    if (!maybeSeconds) return 'Now';
    const diffMin = Math.max(0, Math.floor((Date.now() - maybeSeconds * 1000) / 60000));
    if (diffMin < 1) return 'Now';
    if (diffMin < 60) return `${diffMin}m`;
    const diffHr = Math.floor(diffMin / 60);
    if (diffHr < 24) return `${diffHr}h`;
    return `${Math.floor(diffHr / 24)}d`;
  };

  return (
    <div className="flex-1 min-h-0 flex flex-col lg:flex-row max-w-6xl w-full mx-auto pb-16 lg:pb-0 overflow-hidden">
      {/* Conversations & New Friends Column */}
      <div
        className={`lg:w-[390px] lg:shrink-0 lg:border-r lg:border-white/[0.06] overflow-y-auto px-4 py-4 space-y-6 ${
          selectedConvo ? 'hidden lg:block' : 'block flex-1 min-h-0'
        }`}
      >
        {/* New Friends Strip */}
        <div className="space-y-3">
          <h2 className="font-display text-lg font-bold text-white">New friends</h2>
          <div className="flex items-stretch gap-3 overflow-x-auto no-scrollbar pb-1">
            <button
              type="button"
              onClick={onGoToReactions}
              className="w-28 shrink-0 flex flex-col items-center gap-1.5 cursor-pointer group"
            >
              <div className="relative w-28 h-36 rounded-2xl overflow-hidden bg-[#1B1E28] border border-white/10">
                <img
                  src={pendingReactions[0]?.fromPhoto || currentUser.photoUrl}
                  alt="Reactions preview"
                  referrerPolicy="no-referrer"
                  className="w-full h-full object-cover blur-lg scale-110 brightness-75"
                />
                <div className="absolute inset-0 flex items-center justify-center">
                  <span className="px-3 py-1 rounded-full bg-black/55 border border-amber-300/60 text-amber-300 font-mono-tabular text-xs font-bold">
                    {pendingReactions.length > 99 ? '99+' : pendingReactions.length}
                  </span>
                </div>
              </div>
              <span className="text-xs font-semibold text-white">Reactions</span>
            </button>

            {friendsProfiles.map((friend) => (
              <button
                key={friend.uid}
                type="button"
                onClick={() => void onOpenConversationWith(friend)}
                className="w-28 shrink-0 flex flex-col items-center gap-1.5 cursor-pointer group"
              >
                <div className="relative w-28 h-36 rounded-2xl overflow-hidden bg-[#1B1E28] border border-white/10">
                  <img
                    src={friend.photoUrl}
                    alt={friend.displayName}
                    referrerPolicy="no-referrer"
                    className="w-full h-full object-cover group-hover:scale-105 transition-transform"
                  />
                  {onlineUids.includes(friend.uid) && (
                    <span className="absolute top-2 right-2 w-2.5 h-2.5 rounded-full bg-emerald-400 ring-2 ring-[#0B0C10]" />
                  )}
                </div>
                <span className="text-xs font-semibold text-white truncate max-w-full">
                  {friend.displayName}
                </span>
              </button>
            ))}
          </div>
        </div>

        {/* HyperSurge / Profile Boost Banner */}
        <button
          type="button"
          onClick={() => void handleBoost()}
          disabled={boosting}
          className="w-full rounded-3xl bg-gradient-to-r from-[#7239F5] to-[#5B4DF6] p-4 flex items-center justify-between gap-4 text-left hover:brightness-110 transition cursor-pointer"
        >
          <div className="flex items-center gap-3.5 min-w-0">
            <div className="w-12 h-12 rounded-2xl bg-black/25 flex items-center justify-center shrink-0">
              <Zap className="w-6 h-6 text-white" />
            </div>
            <div className="min-w-0">
              <p className="font-display text-base font-bold text-white truncate">
                {currentUser.isBoosted ? 'HyperSurge Active' : 'Launch a HyperSurge'}
              </p>
              <p className="text-xs text-white/85">
                {currentUser.isBoosted
                  ? 'Your profile is prioritized in Discover & Live'
                  : 'Boost your profile visibility to meet more people'}
              </p>
            </div>
          </div>
          <Sparkles className="w-5 h-5 text-white shrink-0" />
        </button>

        {/* Conversations List */}
        <div className="space-y-3">
          <h2 className="font-display text-lg font-bold text-white">Conversations</h2>
          {conversations.length === 0 ? (
            <div className="bg-[#14161D] border border-white/[0.08] rounded-3xl p-6 text-center space-y-2">
              <p className="text-sm font-semibold text-white">No conversations yet</p>
              <p className="text-xs text-zinc-400">
                Add someone in Discover or accept a Friend Request to start texting and calling.
              </p>
            </div>
          ) : (
            <div className="space-y-1.5">
              {conversations.map((convo) => {
                const otherUid = convo.participants.find((id) => id !== currentUser.uid) || '';
                const other = allKnownProfiles.get(otherUid);
                const isOnline = onlineUids.includes(otherUid);
                const isSelected = selectedConvo?.id === convo.id;
                const isUnread = Boolean(unreadConversationIds?.has(convo.id));

                return (
                  <button
                    key={convo.id}
                    type="button"
                    onClick={() => onSelectConversation(convo.id)}
                    className={`w-full min-h-[68px] p-2.5 rounded-2xl flex items-center gap-3.5 text-left transition-colors cursor-pointer ${
                      isSelected ? 'bg-[#1D202C]' : 'hover:bg-[#151720]'
                    }`}
                  >
                    <div className="relative w-14 h-14 rounded-full overflow-hidden bg-[#1D202A] shrink-0">
                      {other?.photoUrl && (
                        <img
                          src={other.photoUrl}
                          alt={other.displayName}
                          referrerPolicy="no-referrer"
                          className="w-full h-full object-cover"
                        />
                      )}
                      {isOnline && (
                        <span className="absolute bottom-0.5 right-0.5 w-3.5 h-3.5 rounded-full bg-emerald-400 ring-2 ring-[#0B0C10]" />
                      )}
                    </div>

                    <div className="flex-1 min-w-0">
                      <div className="flex items-center gap-2">
                        <span className="text-sm font-bold text-white truncate">
                          {other?.displayName || 'Friend'}
                        </span>
                        {convo.lastMessage === 'Connected on Knect' && (
                          <span className="px-2 py-0.5 rounded-full bg-[#F4CE59] text-zinc-950 text-[10px] font-extrabold tracking-wide shrink-0">
                            ADDED YOU
                          </span>
                        )}
                      </div>
                      <p
                        className={`text-xs truncate mt-0.5 ${
                          isUnread ? 'text-white font-semibold' : 'text-zinc-400'
                        }`}
                      >
                        {convo.lastSenderId === currentUser.uid ? 'You: ' : ''}
                        {convo.lastMessage} · {formatTimestamp(convo.updatedAt)}
                      </p>
                    </div>
                    {isUnread && (
                      <span
                        aria-label="Unread message"
                        className="w-2.5 h-2.5 rounded-full bg-amber-300 shrink-0"
                      />
                    )}
                  </button>
                );
              })}
            </div>
          )}
        </div>
      </div>

      {/* Active Chat Thread */}
      <div
        className={`flex-1 min-h-0 flex flex-col bg-[#0E1016] overflow-hidden ${
          selectedConvo ? 'flex' : 'hidden lg:flex'
        }`}
      >
        {!selectedConvo ? (
          <div className="flex-1 flex flex-col items-center justify-center p-8 text-center space-y-3">
            <div className="w-14 h-14 rounded-2xl bg-[#181B24] flex items-center justify-center">
              <Send className="w-6 h-6 text-violet-400" />
            </div>
            <h3 className="font-display text-xl font-bold text-white">Select a conversation</h3>
            <p className="text-sm text-zinc-400 max-w-sm">
              Choose a friend on the left to send real-time texts, share photos, or start a voice or video call.
            </p>
          </div>
        ) : (
          <>
            {/* Thread Header */}
            <div className="h-16 px-4 border-b border-white/[0.06] flex items-center justify-between gap-3 bg-[#12141C]">
              <div className="flex items-center gap-3 min-w-0">
                <button
                  type="button"
                  onClick={() => onSelectConversation(null)}
                  aria-label="Back to conversations"
                  className="lg:hidden min-w-[44px] min-h-[44px] rounded-full bg-[#1B1E28] text-white flex items-center justify-center cursor-pointer"
                >
                  <ArrowLeft className="w-5 h-5" />
                </button>
                <div className="relative w-10 h-10 rounded-full overflow-hidden bg-[#1D202A] shrink-0">
                  {peerProfile?.photoUrl && (
                    <img
                      src={peerProfile.photoUrl}
                      alt={peerProfile.displayName}
                      referrerPolicy="no-referrer"
                      className="w-full h-full object-cover"
                    />
                  )}
                </div>
                <div className="min-w-0">
                  <p className="text-sm font-bold text-white truncate">
                    {peerProfile?.displayName || 'Friend'}
                  </p>
                  <p className="text-xs text-zinc-400">
                    {onlineUids.includes(peerUid) ? 'Online now' : 'Offline'}
                  </p>
                </div>
              </div>

              <div className="flex items-center gap-2 shrink-0 relative">
                {peerProfile && !peerProfile.isStarter && (
                  <>
                    <button
                      type="button"
                      onClick={() => onStartDirectCall(peerProfile, 'audio')}
                      aria-label="Start audio call"
                      className="min-w-[44px] min-h-[44px] rounded-full bg-[#1C1F2B] hover:bg-[#272B3A] text-white flex items-center justify-center cursor-pointer"
                    >
                      <Phone className="w-4 h-4" />
                    </button>
                    <button
                      type="button"
                      onClick={() => onStartDirectCall(peerProfile, 'video')}
                      aria-label="Start video call"
                      className="min-w-[44px] min-h-[44px] rounded-full bg-violet-600 hover:bg-violet-500 text-white flex items-center justify-center cursor-pointer"
                    >
                      <Video className="w-4 h-4" />
                    </button>
                  </>
                )}
                {onReportConversation && peerUid && (
                  <button
                    type="button"
                    onClick={() => {
                      setReportSent(false);
                      setReportMenuOpen((v) => !v);
                    }}
                    aria-label="Report conversation"
                    title="Report user or message"
                    className="min-w-[44px] min-h-[44px] rounded-full bg-[#1C1F2B] hover:bg-rose-500/20 text-zinc-300 hover:text-rose-200 flex items-center justify-center cursor-pointer"
                  >
                    <Flag className="w-4 h-4" />
                  </button>
                )}

                {reportMenuOpen && onReportConversation && peerUid && (
                  <div className="absolute right-0 top-14 z-30 w-64 rounded-2xl bg-[#161923] border border-white/15 p-3 shadow-2xl space-y-1.5">
                    <p className="text-xs font-bold text-white px-1 pb-1">
                      Report {peerProfile?.displayName || 'User'}
                    </p>
                    {reportSent ? (
                      <p className="text-xs text-emerald-300 px-1 py-2">
                        Report sent to moderation team.
                      </p>
                    ) : (
                      [
                        'Harassment or abusive messages',
                        'Spam, scam, or impersonation',
                        'Inappropriate photos or content',
                      ].map((reason) => (
                        <button
                          key={reason}
                          type="button"
                          onClick={() => {
                            void onReportConversation(
                              peerUid,
                              selectedConvo.id,
                              `DM with ${peerProfile?.displayName || peerUid}: "${(selectedConvo.lastMessage || '').slice(0, 120)}"`,
                              reason
                            ).then(() => {
                              setReportSent(true);
                              setTimeout(() => setReportMenuOpen(false), 1200);
                            });
                          }}
                          className="w-full px-2.5 py-2 rounded-xl bg-[#1F2331] hover:bg-rose-500/20 text-left text-xs text-zinc-200 cursor-pointer"
                        >
                          {reason}
                        </button>
                      ))
                    )}
                  </div>
                )}
              </div>
            </div>

            {/* Messages Scroll Area */}
            <div className="flex-1 min-h-0 overflow-y-auto p-4 space-y-3">
              {messages.map((msg) => {
                const isMine = msg.senderId === currentUser.uid;
                return (
                  <div
                    key={msg.id}
                    className={`flex ${isMine ? 'justify-end' : 'justify-start'}`}
                  >
                    <div
                      className={`max-w-[78%] rounded-2xl px-3.5 py-2.5 space-y-2 ${
                        isMine
                          ? 'bg-violet-600 text-white rounded-br-md'
                          : 'bg-[#1A1D27] text-zinc-100 rounded-bl-md'
                      }`}
                    >
                      {msg.mediaUrl &&
                        (isAudioMediaUrl(msg.mediaUrl) ? (
                          <VoiceMessagePlayer src={msg.mediaUrl} isMine={isMine} />
                        ) : (
                          <img
                            src={msg.mediaUrl}
                            alt="Shared media"
                            referrerPolicy="no-referrer"
                            className="rounded-xl max-h-64 object-cover"
                          />
                        ))}
                      {msg.text && (
                        <p className="text-sm leading-relaxed break-words">{msg.text}</p>
                      )}
                    </div>
                  </div>
                );
              })}
              <div ref={bottomRef} />
            </div>

            {sendError && (
              <p className="px-4 py-1.5 text-xs text-rose-400 bg-[#12141C]">{sendError}</p>
            )}

            {/* Composer */}
            {voiceState === 'recording' ? (
              <div className="p-3 border-t border-white/[0.06] bg-[#12141C] flex items-center gap-2 shrink-0">
                <button
                  type="button"
                  onClick={() => stopVoiceRecording('discard')}
                  aria-label="Cancel voice recording"
                  className="min-w-[44px] min-h-[44px] rounded-full bg-rose-500/15 hover:bg-rose-500/25 text-rose-300 flex items-center justify-center cursor-pointer shrink-0"
                >
                  <Trash2 className="w-5 h-5" />
                </button>

                <div className="flex-1 min-h-[44px] px-4 rounded-full bg-[#1A1D26] border border-rose-500/35 flex items-center justify-between gap-3">
                  <div className="flex items-center gap-2.5 min-w-0">
                    <span className="relative flex h-2.5 w-2.5 shrink-0">
                      <span className="animate-ping absolute inline-flex h-full w-full rounded-full bg-rose-500 opacity-75" />
                      <span className="relative inline-flex rounded-full h-2.5 w-2.5 bg-rose-500" />
                    </span>
                    <span className="text-xs sm:text-sm font-medium text-white truncate">
                      Recording voice...
                    </span>
                  </div>
                  <span className="font-mono-tabular text-xs font-semibold text-rose-300 shrink-0">
                    {formatClock(voiceSeconds)} / {formatClock(MAX_VOICE_SECONDS)}
                  </span>
                </div>

                <button
                  type="button"
                  onClick={() => stopVoiceRecording('preview')}
                  aria-label="Stop and preview recording"
                  title="Stop and preview"
                  className="min-w-[44px] min-h-[44px] rounded-full bg-[#1C1F2A] hover:bg-[#262A38] text-white flex items-center justify-center cursor-pointer shrink-0"
                >
                  <Square className="w-4 h-4" />
                </button>

                <button
                  type="button"
                  disabled={sending}
                  onClick={() => stopVoiceRecording('send')}
                  aria-label="Send voice message"
                  className="min-w-[44px] min-h-[44px] rounded-full bg-emerald-400 hover:bg-emerald-300 text-zinc-950 flex items-center justify-center disabled:opacity-40 cursor-pointer shrink-0"
                >
                  <Send className="w-4 h-4" />
                </button>
              </div>
            ) : voiceState === 'preview' && recordedPreviewUrl ? (
              <div className="p-3 border-t border-white/[0.06] bg-[#12141C] flex items-center gap-2 shrink-0">
                <audio
                  ref={previewAudioRef}
                  src={recordedPreviewUrl}
                  onEnded={() => setPreviewPlaying(false)}
                />
                <button
                  type="button"
                  onClick={cleanupVoiceSession}
                  aria-label="Discard voice recording"
                  className="min-w-[44px] min-h-[44px] rounded-full bg-rose-500/15 hover:bg-rose-500/25 text-rose-300 flex items-center justify-center cursor-pointer shrink-0"
                >
                  <Trash2 className="w-5 h-5" />
                </button>

                <div className="flex-1 min-h-[44px] px-3.5 rounded-full bg-[#1A1D26] border border-violet-500/35 flex items-center justify-between gap-3">
                  <button
                    type="button"
                    onClick={() => {
                      const el = previewAudioRef.current;
                      if (!el) return;
                      if (previewPlaying) {
                        el.pause();
                        setPreviewPlaying(false);
                      } else {
                        el.play()
                          .then(() => setPreviewPlaying(true))
                          .catch(() => setPreviewPlaying(false));
                      }
                    }}
                    className="flex items-center gap-2 text-xs sm:text-sm font-semibold text-white cursor-pointer"
                  >
                    {previewPlaying ? (
                      <Pause className="w-4 h-4 text-violet-300" />
                    ) : (
                      <Play className="w-4 h-4 text-violet-300" />
                    )}
                    <span>{previewPlaying ? 'Pause preview' : 'Play voice clip'}</span>
                  </button>
                  <span className="font-mono-tabular text-xs font-semibold text-zinc-300">
                    {formatClock(voiceSeconds)}
                  </span>
                </div>

                <button
                  type="button"
                  disabled={sending}
                  onClick={() => void handleSendRecordedPreview()}
                  aria-label="Send voice message"
                  className="min-w-[44px] min-h-[44px] rounded-full bg-white hover:bg-zinc-200 text-zinc-950 flex items-center justify-center disabled:opacity-40 cursor-pointer shrink-0"
                >
                  <Send className="w-4 h-4" />
                </button>
              </div>
            ) : (
              <form
                onSubmit={(e) => {
                  e.preventDefault();
                  void sendMessage(text);
                }}
                className="p-3 border-t border-white/[0.06] bg-[#12141C] flex items-center gap-2 shrink-0"
              >
                <label
                  aria-label="Send photo"
                  className="min-w-[44px] min-h-[44px] rounded-full bg-[#1C1F2A] hover:bg-[#262A38] text-zinc-200 flex items-center justify-center cursor-pointer shrink-0"
                >
                  <ImageIcon className="w-5 h-5" />
                  <input
                    type="file"
                    accept="image/*"
                    onChange={handlePhotoUpload}
                    className="hidden"
                  />
                </label>

                <button
                  type="button"
                  disabled={sending}
                  onClick={() => void startVoiceRecording()}
                  aria-label="Record voice message"
                  title="Send audio message"
                  className="min-w-[44px] min-h-[44px] rounded-full bg-[#1C1F2A] hover:bg-[#262A38] text-zinc-200 flex items-center justify-center disabled:opacity-40 cursor-pointer shrink-0"
                >
                  <Mic className="w-5 h-5" />
                </button>

                <input
                  type="text"
                  maxLength={1000}
                  value={text}
                  onChange={(e) => setText(e.target.value)}
                  placeholder="Write a message..."
                  className="flex-1 min-w-0 min-h-[44px] px-4 rounded-full bg-[#1A1D26] border border-white/10 text-sm text-white placeholder:text-zinc-400 focus:outline-none focus:border-violet-500"
                />

                <button
                  type="submit"
                  disabled={sending || !text.trim()}
                  aria-label="Send message"
                  className="min-w-[44px] min-h-[44px] rounded-full bg-white text-zinc-950 flex items-center justify-center hover:bg-zinc-200 disabled:opacity-40 cursor-pointer shrink-0"
                >
                  <Send className="w-4 h-4" />
                </button>
              </form>
            )}
          </>
        )}
      </div>
    </div>
  );
};
