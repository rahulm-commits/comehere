import React, { useEffect, useRef, useState } from 'react';
import {
  ArrowLeft,
  Flag,
  Image as ImageIcon,
  Phone,
  Send,
  Sparkles,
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
  const bottomRef = useRef<HTMLDivElement | null>(null);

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

  const sendMessage = async (payloadText: string, mediaUrl = '') => {
    if (!selectedConvo) return;
    const cleanText = payloadText.trim().slice(0, 1000);
    if (!cleanText && !mediaUrl) return;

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

      await updateDoc(doc(db, 'conversations', selectedConvo.id), {
        lastMessage: cleanText || 'Sent a photo',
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
    await sendMessage('', compressed);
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
    <div className="flex-1 min-h-0 flex flex-col lg:flex-row max-w-6xl w-full mx-auto h-[calc(100dvh-3.5rem)] pb-16 lg:pb-0 overflow-hidden">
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
                      {msg.mediaUrl && (
                        <img
                          src={msg.mediaUrl}
                          alt="Shared media"
                          referrerPolicy="no-referrer"
                          className="rounded-xl max-h-64 object-cover"
                        />
                      )}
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

              <input
                type="text"
                maxLength={1000}
                value={text}
                onChange={(e) => setText(e.target.value)}
                placeholder="Write a message..."
                className="flex-1 min-h-[44px] px-4 rounded-full bg-[#1A1D26] border border-white/10 text-sm text-white placeholder:text-zinc-400 focus:outline-none focus:border-violet-500"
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
          </>
        )}
      </div>
    </div>
  );
};
