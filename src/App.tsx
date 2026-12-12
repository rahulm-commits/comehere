import React, { useCallback, useEffect, useMemo, useRef, useState } from 'react';
import { onAuthStateChanged, signOut, User } from 'firebase/auth';
import {
  addDoc,
  collection,
  deleteDoc,
  doc,
  getDoc,
  onSnapshot,
  query,
  serverTimestamp,
  setDoc,
  updateDoc,
  where,
  writeBatch,
} from 'firebase/firestore';
import { AuthGate } from './components/AuthGate';
import { AdminConsoleModal } from './components/admin/AdminConsoleModal';
import { BottomNav } from './components/BottomNav';
import { ChatView } from './components/ChatView';
import { DirectCallModal } from './components/DirectCallModal';
import { ErrorBoundary } from './components/ErrorBoundary';
import { FriendsView } from './components/FriendsView';
import { LiveRoomModal } from './components/LiveRoomModal';
import { LiveView } from './components/LiveView';
import { getPlatoGameMeta } from './components/games/catalog';
import { ProfileModal } from './components/ProfileModal';
import { OfflineIndicator, PWAInstallButton } from './components/PWAInstallButton';
import { ReactionsView } from './components/ReactionsView';
import { CoinsModal, SearchModal } from './components/SearchAndCoinsModals';
import { SwipeView } from './components/SwipeView';
import { TopBar } from './components/TopBar';
import { CarromArenaMatch } from './components/carrom/CarromArenaMatch';
import { CarromHub } from './components/carrom/CarromHub';
import { useSocket } from './hooks/useSocket';
import { COMMUNITY_PROFILES } from './lib/communityCatalog';
import {
  buyCarromCosmetic,
  claimDailyCarromReward,
  ensureCarromAccount,
  recordCarromMatchOutcome,
  saveCarromPreferences,
  submitCarromReport,
  toggleBlockCarromUser,
} from './lib/carromStore';
import {
  playCarromRewardFx,
  setGameAudioMuted,
  setGameVibrationEnabled,
} from './lib/gameAudio';
import {
  auth,
  db,
  deterministicPairId,
  handleFirestoreError,
  OperationType,
} from './lib/firebase';
import { pushOverlayHistory } from './lib/callHistory';
import { requestCallNotificationPermission } from './lib/callNotification';
import {
  checkUserIsAdmin,
  submitModerationReport,
  subscribeUserBanStatus,
} from './lib/moderationStore';
import {
  CarromInvite,
  CarromProfileDoc,
  CarromVaultDoc,
  ConversationRecord,
  FriendshipRecord,
  IncomingCallInfo,
  LiveRoomInfo,
  LiveRoomInvite,
  ModerationBanDoc,
  PlatoGameId,
  PublicProfile,
  ReactionKind,
  ReactionRecord,
  RoomParticipant,
  RtcSignalMessage,
  SwipeRecord,
  TabId,
} from './types';

function MainApp() {
  const [authReady, setAuthReady] = useState(false);
  const [firebaseUser, setFirebaseUser] = useState<User | null>(null);
  const [profile, setProfile] = useState<PublicProfile | null>(null);
  const [needsOnboarding, setNeedsOnboarding] = useState(false);
  const [coins, setCoins] = useState(5);

  const [activeTab, setActiveTab] = useState<TabId>('swipe');
  const [swipeFilterOpen, setSwipeFilterOpen] = useState(false);
  const [searchOpen, setSearchOpen] = useState(false);
  const [coinsOpen, setCoinsOpen] = useState(false);
  const [profileOpen, setProfileOpen] = useState(false);
  const [isAdmin, setIsAdmin] = useState(false);
  const [adminOpen, setAdminOpen] = useState(false);
  const [banDoc, setBanDoc] = useState<ModerationBanDoc | null>(null);

  const [firestoreProfiles, setFirestoreProfiles] = useState<PublicProfile[]>([]);
  const [swipesSent, setSwipesSent] = useState<SwipeRecord[]>([]);
  const [swipesReceived, setSwipesReceived] = useState<SwipeRecord[]>([]);
  const [starterSwipedIds, setStarterSwipedIds] = useState<string[]>([]);
  const [starterSentReactions, setStarterSentReactions] = useState<ReactionRecord[]>([]);
  const [incomingReactions, setIncomingReactions] = useState<ReactionRecord[]>([]);
  const [sentReactions, setSentReactions] = useState<ReactionRecord[]>([]);
  const [friendships, setFriendships] = useState<FriendshipRecord[]>([]);
  const [conversations, setConversations] = useState<ConversationRecord[]>([]);
  const [selectedConversationId, setSelectedConversationId] = useState<string | null>(null);
  const [seenChatTimes, setSeenChatTimes] = useState<Record<string, number>>({});
  const [matchBanner, setMatchBanner] = useState<PublicProfile | null>(null);
  const [liveInviteBanner, setLiveInviteBanner] = useState<LiveRoomInvite | null>(null);
  const [carromInviteBanner, setCarromInviteBanner] = useState<CarromInvite | null>(null);
  const [carromProfile, setCarromProfile] = useState<CarromProfileDoc | null>(null);
  const [carromVault, setCarromVault] = useState<CarromVaultDoc | null>(null);
  const [lastCarromReward, setLastCarromReward] = useState<{
    matchId: string;
    coinsEarned: number;
    xpEarned: number;
  } | null>(null);
  const [roomToast, setRoomToast] = useState<string | null>(null);
  const [liveExpandNonce, setLiveExpandNonce] = useState(0);
  const [installBannerDismissed, setInstallBannerDismissed] = useState(() => {
    try {
      return sessionStorage.getItem('knect_install_banner_dismissed') === '1';
    } catch {
      return false;
    }
  });

  const [directCall, setDirectCall] = useState<{
    callId: string;
    peer: PublicProfile;
    mode: 'video' | 'audio';
    direction: 'outgoing' | 'incoming';
    status: 'ringing' | 'active';
  } | null>(null);
  const [callMinimized, setCallMinimized] = useState(false);
  const [callBarHost, setCallBarHost] = useState<HTMLDivElement | null>(null);

  const roomRtcHandlersRef = useRef<{
    onPeerJoined?: (roomId: string, peerUid: string) => void;
    onPeerLeft?: (roomId: string, peerUid: string) => void;
    onRtcSignal?: (sig: RtcSignalMessage) => void;
    onHostMuted?: (roomId: string, muted: boolean) => void;
  }>({});
  const directRtcHandlerRef = useRef<((sig: RtcSignalMessage) => void) | null>(null);
  const pendingDirectSignalsRef = useRef<RtcSignalMessage[]>([]);
  const joinedUrlRoomRef = useRef(false);
  const recordedCarromEndRef = useRef<Set<string>>(new Set());

  const allKnownProfiles = useMemo(() => {
    const map = new Map<string, PublicProfile>();
    for (const c of COMMUNITY_PROFILES) {
      map.set(c.uid, c);
    }
    for (const p of firestoreProfiles) {
      map.set(p.uid, p);
    }
    if (profile) {
      map.set(profile.uid, profile);
    }
    return map;
  }, [firestoreProfiles, profile]);

  const allKnownRef = useRef(allKnownProfiles);
  allKnownRef.current = allKnownProfiles;

  const getFirebaseIdToken = useCallback(async (): Promise<string | null> => {
    const user = auth.currentUser;
    if (!user) return null;
    try {
      return await user.getIdToken();
    } catch {
      return null;
    }
  }, []);

  const socket = useSocket(profile, {
    getIdToken: getFirebaseIdToken,
    onPeerJoined: (roomId, peerUid) => {
      roomRtcHandlersRef.current.onPeerJoined?.(roomId, peerUid);
    },
    onPeerLeft: (roomId, peerUid) => {
      roomRtcHandlersRef.current.onPeerLeft?.(roomId, peerUid);
    },
    onRtcSignal: (sig) => {
      if (sig.roomId) {
        roomRtcHandlersRef.current.onRtcSignal?.(sig);
      } else if (sig.callId) {
        if (directRtcHandlerRef.current) {
          directRtcHandlerRef.current(sig);
        } else {
          pendingDirectSignalsRef.current.push(sig);
        }
      }
    },
    onHostMuted: (roomId, muted) => {
      roomRtcHandlersRef.current.onHostMuted?.(roomId, muted);
    },
    onKickedFromRoom: (_roomId, reason) => {
      setRoomToast(reason);
      setTimeout(() => setRoomToast(null), 4000);
    },
    onRoomInvite: (invite) => {
      setLiveInviteBanner(invite);
    },
    onCarromInvite: (invite) => {
      setCarromInviteBanner(invite);
    },
    onCallInvite: (invite: IncomingCallInfo) => {
      const peer = allKnownRef.current.get(invite.fromUid) || {
        uid: invite.fromUid,
        displayName: invite.fromName,
        username: 'friend',
        age: 21,
        location: '',
        bio: '',
        socialHandle: '',
        socialPlatform: 'none',
        photoUrl: invite.fromPhoto,
        photos: [invite.fromPhoto],
        interests: [],
        isDiscoverable: true,
        isBoosted: false,
      };
      setCallMinimized(false);
      setDirectCall({
        callId: invite.callId,
        peer,
        mode: invite.mode,
        direction: 'incoming',
        status: 'ringing',
      });
    },
    onCallAccepted: (_fromUid, callId) => {
      setDirectCall((prev) =>
        prev && prev.callId === callId ? { ...prev, status: 'active' } : prev
      );
    },
    onCallDeclined: (_fromUid, callId) => {
      pendingDirectSignalsRef.current = pendingDirectSignalsRef.current.filter(
        (s) => s.callId !== callId
      );
      setDirectCall((prev) => {
        if (prev && prev.callId === callId) {
          setCallMinimized(false);
          return null;
        }
        return prev;
      });
    },
    onCallEnded: (_fromUid, callId) => {
      pendingDirectSignalsRef.current = pendingDirectSignalsRef.current.filter(
        (s) => s.callId !== callId
      );
      setDirectCall((prev) => {
        if (prev && prev.callId === callId) {
          setCallMinimized(false);
          return null;
        }
        return prev;
      });
    },
  });

  // Auto-join ?live={roomId}&code={accessCode} invite link once connected
  useEffect(() => {
    if (!profile || !socket.connected || joinedUrlRoomRef.current) return;
    joinedUrlRoomRef.current = true;
    const params = new URLSearchParams(window.location.search);
    const liveId = params.get('live');
    const code = params.get('code') || undefined;
    if (!liveId) return;

    socket.joinRoom(liveId, code);
    const url = new URL(window.location.href);
    url.searchParams.delete('live');
    url.searchParams.delete('code');
    window.history.replaceState({}, '', url.toString());
  }, [profile?.uid, socket.connected]);

  useEffect(() => {
    if (!socket.roomError) return;
    setRoomToast(socket.roomError);
    const timer = setTimeout(() => {
      setRoomToast(null);
      socket.setRoomError(null);
    }, 4000);
    return () => clearTimeout(timer);
  }, [socket.roomError]);

  useEffect(() => {
    if (!socket.carromError) return;
    setRoomToast(socket.carromError);
    const timer = setTimeout(() => {
      setRoomToast(null);
      socket.setCarromError(null);
    }, 4000);
    return () => clearTimeout(timer);
  }, [socket.carromError]);

  // Boot Carrom profile, vault, audio/haptics, and socket cosmetics
  useEffect(() => {
    if (!profile) {
      setCarromProfile(null);
      setCarromVault(null);
      return;
    }
    let cancelled = false;
    ensureCarromAccount(profile)
      .then(({ profile: cp, vault: cv }) => {
        if (cancelled) return;
        setCarromProfile(cp);
        setCarromVault(cv);
        setGameAudioMuted(!cv.soundEnabled);
        setGameVibrationEnabled(cv.vibrationEnabled);
      })
      .catch(() => {});
    return () => {
      cancelled = true;
    };
  }, [profile?.uid]);

  useEffect(() => {
    if (!socket.connected || !carromProfile) return;
    socket.syncCarromProfile({
      mmr: carromProfile.elo,
      strikerId: carromProfile.equippedStriker,
      boardId: carromProfile.equippedBoard,
    });
  }, [
    socket.connected,
    carromProfile?.elo,
    carromProfile?.equippedStriker,
    carromProfile?.equippedBoard,
  ]);

  // Record finished Carrom match rewards & history once per finished match
  useEffect(() => {
    const m = socket.carromMatch;
    if (!m || m.status !== 'finished' || !profile || !carromProfile || !carromVault) return;
    const key = `${m.matchId}_${m.endedAt || m.shotHistory.length}`;
    if (recordedCarromEndRef.current.has(key)) return;
    if (!m.players.some((p) => p.uid === profile.uid)) return;
    recordedCarromEndRef.current.add(key);

    recordCarromMatchOutcome(profile.uid, m, carromProfile, carromVault)
      .then((res) => {
        setCarromProfile(res.profile);
        setCarromVault(res.vault);
        setLastCarromReward({
          matchId: m.matchId,
          coinsEarned: res.coinsEarned,
          xpEarned: res.xpEarned,
        });
      })
      .catch(() => {});
  }, [socket.carromMatch?.status, socket.carromMatch?.endedAt, profile?.uid]);

  // Auth State & Profile Boot
  useEffect(() => {
    const unsub = onAuthStateChanged(auth, async (user) => {
      setFirebaseUser(user);
      if (!user) {
        setProfile(null);
        setNeedsOnboarding(false);
        setIsAdmin(false);
        setAdminOpen(false);
        setBanDoc(null);
        setAuthReady(true);
        return;
      }

      try {
        const [snap, adminFlag] = await Promise.all([
          getDoc(doc(db, 'publicProfiles', user.uid)),
          checkUserIsAdmin(user),
        ]);
        setIsAdmin(adminFlag);
        if (snap.exists()) {
          setProfile(snap.data() as PublicProfile);
          setNeedsOnboarding(false);
        } else {
          setProfile(null);
          setNeedsOnboarding(true);
        }
      } catch (err) {
        handleFirestoreError(err, OperationType.GET, `publicProfiles/${user.uid}`);
      } finally {
        setAuthReady(true);
      }
    });
    return () => unsub();
  }, []);

  useEffect(() => {
    if (!firebaseUser) {
      setBanDoc(null);
      return;
    }
    return subscribeUserBanStatus(firebaseUser.uid, setBanDoc);
  }, [firebaseUser?.uid]);

  // Firestore Realtime Subscriptions once authenticated & onboarded
  useEffect(() => {
    if (!firebaseUser || !profile) return;
    const uid = firebaseUser.uid;

    const unsubPrivate = onSnapshot(
      doc(db, 'usersPrivate', uid),
      (snap) => {
        if (snap.exists()) {
          const data = snap.data() as { coins?: number };
          setCoins(typeof data.coins === 'number' ? data.coins : 0);
        }
      },
      (err) => handleFirestoreError(err, OperationType.GET, `usersPrivate/${uid}`)
    );

    const unsubProfiles = onSnapshot(
      query(collection(db, 'publicProfiles'), where('isDiscoverable', '==', true)),
      (snap) => {
        const list = snap.docs
          .map((d) => d.data() as PublicProfile)
          .filter((p) => p.uid !== uid)
          .sort((a, b) => (a.isBoosted === b.isBoosted ? 0 : a.isBoosted ? -1 : 1));
        setFirestoreProfiles(list);
      },
      (err) => handleFirestoreError(err, OperationType.LIST, 'publicProfiles')
    );

    const unsubSwipesSent = onSnapshot(
      query(collection(db, 'swipes'), where('fromUid', '==', uid)),
      (snap) => {
        setSwipesSent(
          snap.docs.map((d) => ({ id: d.id, ...(d.data() as Omit<SwipeRecord, 'id'>) }))
        );
      },
      (err) => handleFirestoreError(err, OperationType.LIST, 'swipes')
    );

    const unsubSwipesReceived = onSnapshot(
      query(collection(db, 'swipes'), where('toUid', '==', uid)),
      (snap) => {
        setSwipesReceived(
          snap.docs.map((d) => ({ id: d.id, ...(d.data() as Omit<SwipeRecord, 'id'>) }))
        );
      },
      (err) => handleFirestoreError(err, OperationType.LIST, 'swipes')
    );

    const unsubIncomingReactions = onSnapshot(
      query(collection(db, 'reactions'), where('toUid', '==', uid)),
      (snap) => {
        const list = snap.docs.map((d) => ({
          id: d.id,
          ...(d.data() as Omit<ReactionRecord, 'id'>),
        }));
        setIncomingReactions(list);
      },
      (err) => handleFirestoreError(err, OperationType.LIST, 'reactions')
    );

    const unsubSentReactions = onSnapshot(
      query(collection(db, 'reactions'), where('fromUid', '==', uid)),
      (snap) => {
        const list = snap.docs.map((d) => ({
          id: d.id,
          ...(d.data() as Omit<ReactionRecord, 'id'>),
        }));
        setSentReactions(list);
      },
      (err) => handleFirestoreError(err, OperationType.LIST, 'reactions')
    );

    const unsubFriendships = onSnapshot(
      query(collection(db, 'friendships'), where('participants', 'array-contains', uid)),
      (snap) => {
        setFriendships(
          snap.docs.map((d) => ({
            id: d.id,
            ...(d.data() as Omit<FriendshipRecord, 'id'>),
          }))
        );
      },
      (err) => handleFirestoreError(err, OperationType.LIST, 'friendships')
    );

    const unsubConversations = onSnapshot(
      query(collection(db, 'conversations'), where('participants', 'array-contains', uid)),
      (snap) => {
        const list = snap.docs
          .map((d) => ({
            id: d.id,
            ...(d.data() as Omit<ConversationRecord, 'id'>),
          }))
          .sort((a, b) => {
            const aSec = (a.updatedAt as { seconds?: number } | null)?.seconds ?? 0;
            const bSec = (b.updatedAt as { seconds?: number } | null)?.seconds ?? 0;
            return bSec - aSec;
          });
        setConversations(list);
      },
      (err) => handleFirestoreError(err, OperationType.LIST, 'conversations')
    );

    return () => {
      unsubPrivate();
      unsubProfiles();
      unsubSwipesSent();
      unsubSwipesReceived();
      unsubIncomingReactions();
      unsubSentReactions();
      unsubFriendships();
      unsubConversations();
    };
  }, [firebaseUser?.uid, profile?.uid]);

  const ensureConversation = useCallback(
    async (otherUid: string, initialMsg = 'Connected on Knect') => {
      if (!profile) return null;
      const convId = deterministicPairId(profile.uid, otherUid);
      if (conversations.some((c) => c.id === convId)) {
        return convId;
      }
      const ref = doc(db, 'conversations', convId);
      try {
        const existing = await getDoc(ref);
        if (!existing.exists()) {
          await setDoc(ref, {
            participants: [profile.uid, otherUid].sort(),
            lastMessage: initialMsg,
            lastSenderId: profile.uid,
            createdAt: serverTimestamp(),
            updatedAt: serverTimestamp(),
          });
        }
        return convId;
      } catch (err) {
        handleFirestoreError(err, OperationType.WRITE, `conversations/${convId}`);
      }
    },
    [profile, conversations]
  );

  // Derived lists
  const swipedTargetIds = useMemo(
    () => new Set([...swipesSent.map((s) => s.toUid), ...starterSwipedIds]),
    [swipesSent, starterSwipedIds]
  );

  const discoverDeck = useMemo(() => {
    const combined = [...firestoreProfiles, ...COMMUNITY_PROFILES];
    return combined.filter((p) => p.uid !== profile?.uid && !swipedTargetIds.has(p.uid));
  }, [firestoreProfiles, profile?.uid, swipedTargetIds]);

  const incomingFriendRequests = useMemo(
    () =>
      friendships.filter(
        (f) => f.status === 'pending' && f.recipientId === profile?.uid
      ),
    [friendships, profile?.uid]
  );

  const sentFriendRequests = useMemo(
    () =>
      friendships.filter(
        (f) => f.status === 'pending' && f.requesterId === profile?.uid
      ),
    [friendships, profile?.uid]
  );

  const acceptedFriendships = useMemo(
    () => friendships.filter((f) => f.status === 'accepted'),
    [friendships]
  );

  const friendUids = useMemo(() => {
    const set = new Set<string>();
    for (const f of acceptedFriendships) {
      for (const id of f.participants) {
        if (id !== profile?.uid) set.add(id);
      }
    }
    return set;
  }, [acceptedFriendships, profile?.uid]);

  const friendsProfiles = useMemo(
    () =>
      Array.from(friendUids)
        .map((id) => allKnownProfiles.get(id))
        .filter((p): p is PublicProfile => Boolean(p)),
    [friendUids, allKnownProfiles]
  );

  const pendingIncomingReactions = useMemo(
    () => incomingReactions.filter((r) => r.status === 'pending'),
    [incomingReactions]
  );

  const allSentReactions = useMemo(
    () => [...sentReactions, ...starterSentReactions],
    [sentReactions, starterSentReactions]
  );

  const getConversationUpdatedMs = useCallback((convo?: ConversationRecord | null): number => {
    if (!convo?.updatedAt || typeof convo.updatedAt !== 'object') return 0;
    const ts = convo.updatedAt as { toMillis?: () => number; seconds?: number };
    if (typeof ts.toMillis === 'function') return ts.toMillis();
    if (typeof ts.seconds === 'number') return ts.seconds * 1000;
    return 0;
  }, []);

  useEffect(() => {
    if (!profile?.uid) {
      setSeenChatTimes({});
      return;
    }
    try {
      const raw = localStorage.getItem(`knect_seen_chats_${profile.uid}`);
      if (raw) {
        const parsed = JSON.parse(raw) as Record<string, number>;
        if (parsed && typeof parsed === 'object') {
          setSeenChatTimes(parsed);
          return;
        }
      }
    } catch {
      // ignore storage errors
    }
    setSeenChatTimes({});
  }, [profile?.uid]);

  const markConversationSeen = useCallback(
    (convId: string, convo?: ConversationRecord | null) => {
      if (!profile?.uid || !convId) return;
      const target = convo || conversations.find((c) => c.id === convId) || null;
      const seenVal = Math.max(getConversationUpdatedMs(target), Date.now());
      setSeenChatTimes((prev) => {
        if ((prev[convId] ?? 0) >= seenVal) return prev;
        const next = { ...prev, [convId]: seenVal };
        try {
          localStorage.setItem(`knect_seen_chats_${profile.uid}`, JSON.stringify(next));
        } catch {
          // ignore storage errors
        }
        return next;
      });
    },
    [profile?.uid, conversations, getConversationUpdatedMs]
  );

  useEffect(() => {
    if (activeTab !== 'chat' || !selectedConversationId) return;
    const activeConvo = conversations.find((c) => c.id === selectedConversationId);
    if (!activeConvo) return;
    const convoMs = getConversationUpdatedMs(activeConvo);
    const prevSeen = seenChatTimes[selectedConversationId] ?? 0;
    if (prevSeen < convoMs || !(selectedConversationId in seenChatTimes)) {
      markConversationSeen(selectedConversationId, activeConvo);
    }
  }, [
    activeTab,
    selectedConversationId,
    conversations,
    seenChatTimes,
    getConversationUpdatedMs,
    markConversationSeen,
  ]);

  const unreadConversationIds = useMemo(() => {
    const unread = new Set<string>();
    if (!profile?.uid) return unread;
    for (const c of conversations) {
      if (!c.lastSenderId || c.lastSenderId === profile.uid) continue;
      if (activeTab === 'chat' && selectedConversationId === c.id) continue;
      const convoMs = getConversationUpdatedMs(c);
      const seenMs = seenChatTimes[c.id] ?? 0;
      if ((convoMs === 0 && !(c.id in seenChatTimes)) || convoMs > seenMs) {
        unread.add(c.id);
      }
    }
    return unread;
  }, [
    conversations,
    profile?.uid,
    activeTab,
    selectedConversationId,
    seenChatTimes,
    getConversationUpdatedMs,
  ]);

  // Swipe & Social Actions
  const handleSwipePass = async (target: PublicProfile) => {
    if (!profile) return;
    if (target.isStarter) {
      setStarterSwipedIds((prev) => [...prev, target.uid]);
      return;
    }
    const swipeId = `${profile.uid}_${target.uid}`;
    try {
      await setDoc(doc(db, 'swipes', swipeId), {
        fromUid: profile.uid,
        toUid: target.uid,
        direction: 'pass',
        createdAt: serverTimestamp(),
      });
    } catch (err) {
      handleFirestoreError(err, OperationType.WRITE, `swipes/${swipeId}`);
    }
  };

  const handleSendFriendRequest = async (target: PublicProfile) => {
    if (!profile) return;
    if (target.isStarter) {
      setStarterSwipedIds((prev) => [...prev, target.uid]);
      return;
    }

    const pairId = deterministicPairId(profile.uid, target.uid);
    const existingFriendship = friendships.find((f) => f.id === pairId);

    if (existingFriendship) {
      if (
        existingFriendship.status === 'pending' &&
        existingFriendship.recipientId === profile.uid
      ) {
        await handleAcceptFriendship(existingFriendship);
      }
      return;
    }

    try {
      await setDoc(doc(db, 'friendships', pairId), {
        participants: [profile.uid, target.uid].sort(),
        requesterId: profile.uid,
        recipientId: target.uid,
        status: 'pending',
        createdAt: serverTimestamp(),
        updatedAt: serverTimestamp(),
      });

      // Also notify them in Reactions ("Added you")
      await addDoc(collection(db, 'reactions'), {
        fromUid: profile.uid,
        fromName: profile.displayName,
        fromPhoto: profile.photoUrl,
        toUid: target.uid,
        targetPhotoUrl: target.photoUrl,
        kind: 'added_you',
        message: 'Added you',
        emoji: '💛',
        revealed: false,
        status: 'pending',
        createdAt: serverTimestamp(),
        updatedAt: serverTimestamp(),
      });
    } catch (err) {
      handleFirestoreError(err, OperationType.WRITE, `friendships/${pairId}`);
    }
  };

  const handleSwipeLike = async (target: PublicProfile) => {
    if (!profile) return;
    if (target.isStarter) {
      setStarterSwipedIds((prev) => [...prev, target.uid]);
      return;
    }

    const swipeId = `${profile.uid}_${target.uid}`;
    try {
      await setDoc(doc(db, 'swipes', swipeId), {
        fromUid: profile.uid,
        toUid: target.uid,
        direction: 'like',
        createdAt: serverTimestamp(),
      });

      const alreadyLikedMe = swipesReceived.some(
        (s) => s.fromUid === target.uid && s.direction === 'like'
      );
      const pairId = deterministicPairId(profile.uid, target.uid);
      const existingF = friendships.find((f) => f.id === pairId);

      if (existingF && existingF.status === 'pending' && existingF.recipientId === profile.uid) {
        await handleAcceptFriendship(existingF);
        setMatchBanner(target);
      } else if (alreadyLikedMe) {
        await ensureConversation(target.uid, 'Matched on Knect!');
        setMatchBanner(target);
      } else {
        await handleSendFriendRequest(target);
      }
    } catch (err) {
      handleFirestoreError(err, OperationType.WRITE, `swipes/${swipeId}`);
    }
  };

  const handleSendReaction = async (
    target: PublicProfile,
    opts: { kind: ReactionKind; message: string; emoji: string; targetPhotoUrl: string }
  ) => {
    if (!profile) return;
    if (target.isStarter) {
      setStarterSentReactions((prev) => [
        {
          id: `starter_${Date.now()}`,
          fromUid: profile.uid,
          fromName: profile.displayName,
          fromPhoto: profile.photoUrl,
          toUid: target.uid,
          targetPhotoUrl: opts.targetPhotoUrl,
          kind: opts.kind,
          message: opts.message,
          emoji: opts.emoji,
          revealed: false,
          status: 'pending',
        },
        ...prev,
      ]);
      return;
    }

    try {
      await addDoc(collection(db, 'reactions'), {
        fromUid: profile.uid,
        fromName: profile.displayName,
        fromPhoto: profile.photoUrl,
        toUid: target.uid,
        targetPhotoUrl: opts.targetPhotoUrl,
        kind: opts.kind,
        message: opts.message.slice(0, 240),
        emoji: opts.emoji.slice(0, 16),
        revealed: false,
        status: 'pending',
        createdAt: serverTimestamp(),
        updatedAt: serverTimestamp(),
      });
    } catch (err) {
      handleFirestoreError(err, OperationType.WRITE, 'reactions');
    }
  };

  const handleRevealOneReaction = async (reaction: ReactionRecord) => {
    try {
      await updateDoc(doc(db, 'reactions', reaction.id), {
        revealed: true,
        updatedAt: serverTimestamp(),
      });
    } catch (err) {
      handleFirestoreError(err, OperationType.UPDATE, `reactions/${reaction.id}`);
    }
  };

  const handleRevealAllReactions = async () => {
    const unrevealed = incomingReactions.filter(
      (r) => !r.revealed && r.status !== 'dismissed'
    );
    if (unrevealed.length === 0) return;
    try {
      const batch = writeBatch(db);
      for (const r of unrevealed) {
        batch.update(doc(db, 'reactions', r.id), {
          revealed: true,
          updatedAt: serverTimestamp(),
        });
      }
      await batch.commit();
    } catch (err) {
      handleFirestoreError(err, OperationType.UPDATE, 'reactions');
    }
  };

  const handleAcceptReaction = async (reaction: ReactionRecord) => {
    if (!profile) return;
    try {
      await updateDoc(doc(db, 'reactions', reaction.id), {
        revealed: true,
        status: 'accepted',
        updatedAt: serverTimestamp(),
      });

      const pairId = deterministicPairId(profile.uid, reaction.fromUid);
      const existingF = friendships.find((f) => f.id === pairId);
      if (existingF && existingF.status === 'pending' && existingF.recipientId === profile.uid) {
        await updateDoc(doc(db, 'friendships', pairId), {
          status: 'accepted',
          updatedAt: serverTimestamp(),
        });
      } else if (!existingF) {
        // Create accepted conversation directly after mutual reaction acceptance
        await setDoc(doc(db, 'friendships', pairId), {
          participants: [profile.uid, reaction.fromUid].sort(),
          requesterId: profile.uid,
          recipientId: reaction.fromUid,
          status: 'pending',
          createdAt: serverTimestamp(),
          updatedAt: serverTimestamp(),
        });
      }

      const convId = await ensureConversation(
        reaction.fromUid,
        reaction.message || 'Connected via Reactions'
      );
      if (convId) {
        setSelectedConversationId(convId);
        setActiveTab('chat');
      }
    } catch (err) {
      handleFirestoreError(err, OperationType.UPDATE, `reactions/${reaction.id}`);
    }
  };

  const handleDismissReaction = async (reaction: ReactionRecord) => {
    try {
      await updateDoc(doc(db, 'reactions', reaction.id), {
        revealed: true,
        status: 'dismissed',
        updatedAt: serverTimestamp(),
      });
    } catch (err) {
      handleFirestoreError(err, OperationType.UPDATE, `reactions/${reaction.id}`);
    }
  };

  const handleAcceptFriendship = async (friendship: FriendshipRecord) => {
    if (!profile) return;
    try {
      await updateDoc(doc(db, 'friendships', friendship.id), {
        status: 'accepted',
        updatedAt: serverTimestamp(),
      });
      const otherUid = friendship.participants.find((id) => id !== profile.uid);
      if (otherUid) {
        await ensureConversation(otherUid, 'Connected on Knect');
      }
    } catch (err) {
      handleFirestoreError(err, OperationType.UPDATE, `friendships/${friendship.id}`);
    }
  };

  const handleDeclineFriendship = async (friendship: FriendshipRecord) => {
    try {
      await deleteDoc(doc(db, 'friendships', friendship.id));
    } catch (err) {
      handleFirestoreError(err, OperationType.DELETE, `friendships/${friendship.id}`);
    }
  };

  const handleResetPasses = async () => {
    setStarterSwipedIds([]);
    const passes = swipesSent.filter((s) => s.direction === 'pass');
    if (passes.length === 0) return;
    try {
      const batch = writeBatch(db);
      for (const p of passes) {
        batch.delete(doc(db, 'swipes', p.id));
      }
      await batch.commit();
    } catch (err) {
      handleFirestoreError(err, OperationType.DELETE, 'swipes');
    }
  };

  const handleBoostProfile = async () => {
    if (!profile) return;
    const nextBoost = !profile.isBoosted;
    try {
      if (nextBoost && coins > 0) {
        await updateDoc(doc(db, 'usersPrivate', profile.uid), {
          coins: coins - 1,
          updatedAt: serverTimestamp(),
        });
      }
      await updateDoc(doc(db, 'publicProfiles', profile.uid), {
        isBoosted: nextBoost,
        updatedAt: serverTimestamp(),
      });
      setProfile({ ...profile, isBoosted: nextBoost });
    } catch (err) {
      handleFirestoreError(err, OperationType.UPDATE, `publicProfiles/${profile.uid}`);
    }
  };

  const handleOpenChatWithFriend = async (friend: PublicProfile) => {
    const convId = await ensureConversation(friend.uid, 'Say hi!');
    if (convId) {
      setSelectedConversationId(convId);
      setActiveTab('chat');
    }
  };

  const handleStartDirectCall = (peer: PublicProfile, mode: 'video' | 'audio') => {
    const callId = `call_${Date.now()}_${Math.random().toString(36).slice(2, 7)}`;
    pushOverlayHistory('call', callId);
    void requestCallNotificationPermission();
    setCallMinimized(false);
    setDirectCall({
      callId,
      peer,
      mode,
      direction: 'outgoing',
      status: 'ringing',
    });
    socket.sendCallEvent('call:invite', peer.uid, callId, mode);
  };

  if (!authReady) {
    return (
      <div className="min-h-screen bg-[#0B0C10] text-zinc-200 flex items-center justify-center">
        <div className="flex flex-col items-center gap-3">
          <span className="font-display text-3xl font-extrabold italic text-white">
            knect
          </span>
          <span className="text-xs text-zinc-400">Connecting...</span>
        </div>
      </div>
    );
  }

  if (!firebaseUser || needsOnboarding || !profile) {
    return (
      <AuthGate
        firebaseUser={firebaseUser}
        needsOnboarding={needsOnboarding}
        onProfileCreated={(created) => {
          setProfile(created);
          setNeedsOnboarding(false);
        }}
      />
    );
  }

  const activeBanReason =
    banDoc?.status === 'banned' ? banDoc.reason : socket.moderationBanNotice;

  if (activeBanReason && !isAdmin) {
    return (
      <div className="min-h-screen bg-[#0B0C10] text-zinc-100 flex items-center justify-center p-6">
        <div className="max-w-md w-full rounded-3xl bg-[#13151C] border border-rose-500/30 p-7 text-center space-y-5 shadow-2xl">
          <div className="space-y-2">
            <h1 className="font-display text-2xl font-bold text-white">
              Account Suspended
            </h1>
            <p className="text-sm text-zinc-300 leading-relaxed">
              Your access to Knect has been restricted by moderation.
            </p>
            <p className="text-xs text-rose-200 bg-rose-500/10 border border-rose-500/25 rounded-xl px-3.5 py-2.5">
              Reason: {activeBanReason}
            </p>
          </div>
          <button
            type="button"
            onClick={() => void signOut(auth)}
            className="w-full min-h-[44px] rounded-full bg-white text-zinc-950 font-semibold text-sm hover:bg-zinc-200 cursor-pointer"
          >
            Sign Out
          </button>
        </div>
      </div>
    );
  }

  return (
    <div className="min-h-screen bg-[#0B0C10] text-zinc-100 flex flex-col lg:flex-row">
      <BottomNav
        activeTab={activeTab}
        onSelectTab={setActiveTab}
        unreadChats={unreadConversationIds.size}
        pendingReactions={pendingIncomingReactions.length}
        pendingFriendRequests={incomingFriendRequests.length}
        activeLiveCount={socket.liveRooms.length}
      />

      <div
        className={`flex-1 flex flex-col min-w-0 ${
          activeTab === 'chat' ? 'h-[100dvh] overflow-hidden' : 'min-h-screen'
        }`}
      >
        <div className="sticky top-0 z-30 shrink-0">
          <div ref={setCallBarHost} />
          <TopBar
            activeTab={activeTab}
            coins={coins}
            profile={profile}
            isAdmin={isAdmin}
            onOpenAdmin={() => setAdminOpen(true)}
            onOpenFilter={() => {
              if (activeTab === 'swipe') setSwipeFilterOpen(true);
            }}
            onOpenSearch={() => setSearchOpen(true)}
            onOpenCoins={() => setCoinsOpen(true)}
            onOpenProfile={() => setProfileOpen(true)}
          />
        </div>

        {!installBannerDismissed && (
          <PWAInstallButton
            variant="banner"
            onDismiss={() => {
              setInstallBannerDismissed(true);
              try {
                sessionStorage.setItem('knect_install_banner_dismissed', '1');
              } catch {
                // Ignore storage restrictions
              }
            }}
          />
        )}

        {activeTab === 'swipe' && (
          <SwipeView
            profiles={discoverDeck}
            onlineUids={socket.onlineUids}
            onSwipePass={handleSwipePass}
            onSwipeLike={handleSwipeLike}
            onSendReaction={handleSendReaction}
            onResetPasses={() => void handleResetPasses()}
            filterOpen={swipeFilterOpen}
            onCloseFilter={() => setSwipeFilterOpen(false)}
          />
        )}

        {activeTab === 'chat' && (
          <ChatView
            currentUser={profile}
            conversations={conversations}
            friendsProfiles={friendsProfiles}
            allKnownProfiles={allKnownProfiles}
            onlineUids={socket.onlineUids}
            pendingReactions={pendingIncomingReactions}
            selectedConversationId={selectedConversationId}
            unreadConversationIds={unreadConversationIds}
            onSelectConversation={(id) => {
              setSelectedConversationId(id);
              if (id) markConversationSeen(id);
            }}
            onGoToReactions={() => setActiveTab('reactions')}
            onBoostProfile={handleBoostProfile}
            onStartDirectCall={handleStartDirectCall}
            onOpenConversationWith={handleOpenChatWithFriend}
            onReportConversation={async (targetUid, conversationId, summary, reason) => {
              await submitModerationReport({
                reporterUid: profile.uid,
                targetUid,
                category: 'chat',
                contextId: conversationId,
                contextSummary: summary,
                reason,
              });
            }}
          />
        )}

        {activeTab === 'reactions' && (
          <ReactionsView
            incomingReactions={incomingReactions}
            sentReactions={allSentReactions}
            onRevealOne={handleRevealOneReaction}
            onRevealAll={handleRevealAllReactions}
            onAcceptReaction={handleAcceptReaction}
            onDismissReaction={handleDismissReaction}
          />
        )}

        {activeTab === 'friends' && (
          <FriendsView
            currentUser={profile}
            incomingRequests={incomingFriendRequests}
            sentRequests={sentFriendRequests}
            acceptedFriends={acceptedFriendships}
            discoverableUsers={[...firestoreProfiles, ...COMMUNITY_PROFILES]}
            allKnownProfiles={allKnownProfiles}
            onlineUids={socket.onlineUids}
            onAcceptRequest={handleAcceptFriendship}
            onDeclineRequest={handleDeclineFriendship}
            onSendFriendRequest={handleSendFriendRequest}
            onOpenChat={handleOpenChatWithFriend}
            onRemoveFriend={handleDeclineFriendship}
          />
        )}

        {activeTab === 'live' && (
          <LiveView
            currentUser={profile}
            coins={coins}
            liveRooms={socket.liveRooms}
            friendsProfiles={friendsProfiles}
            onStartLive={(opts) => {
              pushOverlayHistory('live', 'pending_live');
              void requestCallNotificationPermission();
              socket.createRoom({
                title: opts.title,
                mode: 'video',
                isBoosted: opts.isBoosted,
                isPrivate: opts.isPrivate,
                camOn: opts.camOn,
                micOn: opts.micOn,
                screenSharing: false,
                audioSharing: false,
              });
            }}
            onJoinLive={(room: LiveRoomInfo) => {
              pushOverlayHistory('live', room.id);
              void requestCallNotificationPermission();
              if (socket.activeRoom?.id === room.id) {
                setLiveExpandNonce((n) => n + 1);
              } else {
                socket.joinRoom(room.id);
              }
            }}
            onPlayPlatoGame={(gameId: PlatoGameId) => {
              if (socket.activeRoom) {
                socket.startRoomGame(gameId);
                setLiveExpandNonce((n) => n + 1);
              } else {
                pushOverlayHistory('live', 'pending_live');
                const meta = getPlatoGameMeta(gameId);
                socket.createRoom({
                  title: `${meta.name} · Live`,
                  mode: 'video',
                  isBoosted: false,
                  isPrivate: false,
                  camOn: false,
                  micOn: true,
                  screenSharing: false,
                  audioSharing: false,
                  initialGame: gameId,
                });
              }
            }}
          />
        )}

        {activeTab === 'carrom' && (
          socket.carromMatch ? (
            <CarromArenaMatch
              match={socket.carromMatch}
              currentUser={profile}
              carromVault={carromVault}
              friendsProfiles={friendsProfiles}
              friendUids={friendUids}
              onlineUids={socket.onlineUids}
              connected={socket.connected}
              pingMs={socket.carromPingMs}
              floatingReactions={socket.carromReactions}
              lastMatchReward={lastCarromReward}
              onShoot={socket.shootCarrom}
              onSendChat={socket.sendCarromChat}
              onSendReaction={socket.sendCarromReaction}
              onToggleReady={socket.toggleCarromReady}
              onAddBot={socket.addCarromBot}
              onStartLobby={socket.startCarromLobby}
              onInviteFriend={socket.inviteCarromFriend}
              onRematch={socket.voteCarromRematch}
              onForfeit={socket.forfeitCarromMatch}
              onLeave={socket.leaveCarromMatch}
              onSendFriendRequest={handleSendFriendRequest}
              onReportPlayer={async (targetUid, reason) => {
                await submitCarromReport(
                  profile.uid,
                  targetUid,
                  socket.carromMatch?.matchId || 'carrom',
                  reason
                );
              }}
              onToggleBlockPlayer={async (targetUid) => {
                if (!carromVault) return;
                const next = await toggleBlockCarromUser(profile.uid, targetUid, carromVault);
                setCarromVault(next);
              }}
              onToggleSound={async () => {
                if (!carromVault) return;
                const nextSound = !carromVault.soundEnabled;
                setGameAudioMuted(!nextSound);
                const updated = await saveCarromPreferences(
                  profile.uid,
                  { soundEnabled: nextSound },
                  carromVault
                );
                setCarromVault(updated);
              }}
              onToggleVibration={async () => {
                if (!carromVault) return;
                const nextVib = !carromVault.vibrationEnabled;
                setGameVibrationEnabled(nextVib);
                const updated = await saveCarromPreferences(
                  profile.uid,
                  { vibrationEnabled: nextVib },
                  carromVault
                );
                setCarromVault(updated);
              }}
            />
          ) : (
            <CarromHub
              currentUser={profile}
              carromProfile={carromProfile}
              carromVault={carromVault}
              friendsProfiles={friendsProfiles}
              allKnownProfiles={allKnownProfiles}
              onlineUids={socket.onlineUids}
              connected={socket.connected}
              tables={socket.carromTables}
              queueState={socket.carromQueueState}
              onStartPractice={socket.startCarromPractice}
              onJoinQuickMatch={socket.joinCarromQueue}
              onLeaveQueue={socket.leaveCarromQueue}
              onFillQueueWithBot={socket.fillCarromQueueWithBot}
              onCreateRoom={socket.createCarromRoom}
              onJoinByCode={socket.joinCarromByCode}
              onSpectateMatch={socket.spectateCarromMatch}
              onJoinMatch={socket.joinCarromMatch}
              onInviteFriend={socket.inviteCarromFriend}
              onRefreshTables={socket.refreshCarromTables}
              onClaimDaily={async () => {
                if (!carromVault) return;
                const res = await claimDailyCarromReward(profile.uid, carromVault);
                if (res) {
                  setCarromVault(res.vault);
                  playCarromRewardFx();
                  setRoomToast(`Claimed +${res.rewardCoins} Carrom Coins! Streak ${res.vault.dailyStreak}`);
                  setTimeout(() => setRoomToast(null), 3200);
                }
              }}
              onBuyOrEquip={async (kind, itemId) => {
                if (!carromVault || !carromProfile) return;
                const res = await buyCarromCosmetic(
                  profile.uid,
                  kind,
                  itemId,
                  carromVault,
                  carromProfile
                );
                setCarromVault(res.vault);
                setCarromProfile(res.profile);
              }}
              onToggleSound={async () => {
                if (!carromVault) return;
                const nextSound = !carromVault.soundEnabled;
                setGameAudioMuted(!nextSound);
                const updated = await saveCarromPreferences(
                  profile.uid,
                  { soundEnabled: nextSound },
                  carromVault
                );
                setCarromVault(updated);
              }}
              onToggleVibration={async () => {
                if (!carromVault) return;
                const nextVib = !carromVault.vibrationEnabled;
                setGameVibrationEnabled(nextVib);
                const updated = await saveCarromPreferences(
                  profile.uid,
                  { vibrationEnabled: nextVib },
                  carromVault
                );
                setCarromVault(updated);
              }}
              onUnblockUser={async (targetUid) => {
                if (!carromVault) return;
                const updated = await toggleBlockCarromUser(profile.uid, targetUid, carromVault);
                setCarromVault(updated);
              }}
            />
          )
        )}
      </div>

      {/* Carrom Friend Challenge Toast */}
      {carromInviteBanner && (
        <div className="fixed top-16 left-4 z-50 max-w-xs w-[90vw] bg-[#08242C]/95 backdrop-blur-xl border border-emerald-400/40 rounded-2xl p-3.5 shadow-2xl flex items-center justify-between gap-3">
          <div className="flex items-center gap-2.5 min-w-0">
            {carromInviteBanner.fromPhoto && (
              <img
                src={carromInviteBanner.fromPhoto}
                alt={carromInviteBanner.fromName}
                referrerPolicy="no-referrer"
                className="w-10 h-10 rounded-full object-cover shrink-0"
              />
            )}
            <div className="min-w-0">
              <p className="text-xs font-bold text-white truncate">
                {carromInviteBanner.fromName} challenged you
              </p>
              <p className="text-[11px] text-emerald-200/80 truncate capitalize">
                Carrom · {carromInviteBanner.ruleset} · #{carromInviteBanner.code}
              </p>
            </div>
          </div>
          <div className="flex items-center gap-1.5 shrink-0">
            <button
              type="button"
              onClick={() => setCarromInviteBanner(null)}
              className="min-h-[32px] px-2.5 rounded-full bg-white/10 text-xs text-zinc-300 cursor-pointer"
            >
              Later
            </button>
            <button
              type="button"
              onClick={() => {
                const matchId = carromInviteBanner.matchId;
                setCarromInviteBanner(null);
                setActiveTab('carrom');
                socket.joinCarromMatch(matchId);
              }}
              className="min-h-[32px] px-3 rounded-full bg-emerald-400 text-zinc-950 font-bold text-xs cursor-pointer"
            >
              Play
            </button>
          </div>
        </div>
      )}

      {/* Live Room Invite Toast */}
      {liveInviteBanner && !socket.activeRoom && (
        <div className="fixed top-16 right-4 z-50 max-w-xs w-[90vw] bg-[#161924]/95 backdrop-blur-xl border border-white/15 rounded-2xl p-3.5 shadow-2xl flex items-center justify-between gap-3">
          <div className="flex items-center gap-2.5 min-w-0">
            {liveInviteBanner.fromPhoto && (
              <img
                src={liveInviteBanner.fromPhoto}
                alt={liveInviteBanner.fromName}
                referrerPolicy="no-referrer"
                className="w-10 h-10 rounded-full object-cover shrink-0"
              />
            )}
            <div className="min-w-0">
              <p className="text-xs font-bold text-white truncate">
                {liveInviteBanner.fromName} invited you
              </p>
              <p className="text-[11px] text-zinc-400 truncate">
                {liveInviteBanner.isPrivate ? '🔒 ' : ''}
                {liveInviteBanner.roomTitle}
              </p>
            </div>
          </div>
          <div className="flex items-center gap-1.5 shrink-0">
            <button
              type="button"
              onClick={() => setLiveInviteBanner(null)}
              className="min-h-[32px] px-2.5 rounded-full bg-[#222634] text-xs text-zinc-300 cursor-pointer"
            >
              Later
            </button>
            <button
              type="button"
              onClick={() => {
                const targetId = liveInviteBanner.roomId;
                const accessCode = liveInviteBanner.accessCode;
                pushOverlayHistory('live', targetId);
                void requestCallNotificationPermission();
                setLiveInviteBanner(null);
                socket.joinRoom(targetId, accessCode);
              }}
              className="min-h-[32px] px-3 rounded-full bg-white text-zinc-950 font-semibold text-xs cursor-pointer"
            >
              Join
            </button>
          </div>
        </div>
      )}

      {/* Kicked / Room Notice Toast */}
      {roomToast && (
        <div className="fixed top-16 left-1/2 -translate-x-1/2 z-50 px-4 py-2 rounded-full bg-[#191C26]/95 border border-white/15 text-xs font-semibold text-white shadow-xl">
          {roomToast}
        </div>
      )}

      {/* Active Live Room Overlay */}
      {socket.activeRoom && (
        <LiveRoomModal
          key={socket.activeRoom.id}
          room={socket.activeRoom}
          currentUser={profile}
          expandNonce={liveExpandNonce}
          callBarHost={callBarHost}
          chatMessages={socket.roomChat}
          floatingReactions={socket.floatingReactions}
          roomGame={socket.roomGame}
          friendsProfiles={friendsProfiles}
          friendUids={friendUids}
          onUpdateMediaState={socket.updateMediaState}
          onPullUpWatcher={socket.pullUpWatcher}
          onMoveToWatcher={socket.moveToWatcher}
          onKickParticipant={socket.kickParticipant}
          onEndRoom={socket.endRoom}
          onMuteParticipant={socket.muteParticipant}
          onUpdateRoomTitle={socket.updateRoomTitle}
          onUpdateRoomPrivacy={socket.updateRoomPrivacy}
          onInviteFriend={(friendUid) => {
            if (socket.activeRoom) {
              socket.inviteToRoom(friendUid, socket.activeRoom.id);
            }
          }}
          onReportRoom={(roomId, reason) => {
            socket.reportRoom(roomId, reason);
            void submitModerationReport({
              reporterUid: profile.uid,
              targetUid: socket.activeRoom?.hostUid || 'reported_content',
              category: 'live',
              contextId: roomId,
              contextSummary: `Live room "${socket.activeRoom?.title || roomId}"`,
              reason,
            }).catch(() => {});
          }}
          onRaiseHand={socket.raiseHand}
          onSendChat={socket.sendRoomChat}
          onSendReaction={socket.sendRoomReaction}
          onAddParticipantFriend={(p: RoomParticipant) => {
            const target = allKnownProfiles.get(p.uid) || {
              uid: p.uid,
              displayName: p.displayName,
              username: p.username,
              age: 21,
              location: '',
              bio: '',
              socialHandle: '',
              socialPlatform: 'none',
              photoUrl: p.photoUrl,
              photos: [p.photoUrl],
              interests: [],
              isDiscoverable: true,
              isBoosted: false,
            };
            void handleSendFriendRequest(target);
          }}
          onStartRoomGame={socket.startRoomGame}
          onJoinGameSeat={socket.joinGameSeat}
          onAssignGamePlayer={socket.assignGamePlayer}
          onRemoveGamePlayer={socket.removeGamePlayer}
          onAddGameBot={socket.addGameBot}
          onSetGameMaxPlayers={socket.setGameMaxPlayers}
          onBeginRoomGame={socket.beginRoomGame}
          onSendGameAction={socket.sendGameAction}
          onResetRoomGame={socket.resetRoomGame}
          onCloseRoomGame={socket.closeRoomGame}
          onSendRtcSignal={socket.sendRtcSignal}
          registerRtcHandlers={(handlers) => {
            roomRtcHandlersRef.current = handlers;
          }}
        />
      )}

      {/* Direct 1-on-1 Call Modal */}
      {directCall && (
        <DirectCallModal
          key={directCall.callId}
          currentUser={profile}
          callState={directCall}
          minimized={callMinimized}
          onMinimizedChange={setCallMinimized}
          callBarHost={callBarHost}
          onAcceptIncoming={(invite) => {
            socket.sendCallEvent('call:accept', invite.fromUid, invite.callId, invite.mode);
            setDirectCall((prev) => (prev ? { ...prev, status: 'active' } : null));
          }}
          onDeclineIncoming={(invite) => {
            socket.sendCallEvent('call:decline', invite.fromUid, invite.callId);
            setCallMinimized(false);
            setDirectCall(null);
          }}
          onEndCall={() => {
            pendingDirectSignalsRef.current = pendingDirectSignalsRef.current.filter(
              (s) => s.callId !== directCall.callId
            );
            socket.sendCallEvent('call:end', directCall.peer.uid, directCall.callId);
            setCallMinimized(false);
            setDirectCall(null);
          }}
          onSendRtcSignal={socket.sendRtcSignal}
          registerDirectRtcHandler={(handler) => {
            directRtcHandlerRef.current = handler;
            if (handler && pendingDirectSignalsRef.current.length > 0) {
              const queued = pendingDirectSignalsRef.current;
              pendingDirectSignalsRef.current = [];
              queued.forEach((sig) => handler(sig));
            }
          }}
        />
      )}

      {/* Match Celebration Modal */}
      {matchBanner && (
        <div className="fixed inset-0 z-50 bg-black/80 backdrop-blur-sm flex items-center justify-center p-4">
          <div className="max-w-sm w-full bg-[#13151C] border border-white/10 rounded-3xl p-6 text-center space-y-5">
            <div className="flex items-center justify-center -space-x-4">
              <img
                src={profile.photoUrl}
                alt={profile.displayName}
                referrerPolicy="no-referrer"
                className="w-20 h-20 rounded-full object-cover ring-4 ring-[#13151C]"
              />
              <img
                src={matchBanner.photoUrl}
                alt={matchBanner.displayName}
                referrerPolicy="no-referrer"
                className="w-20 h-20 rounded-full object-cover ring-4 ring-[#13151C]"
              />
            </div>
            <div className="space-y-1">
              <h3 className="font-display text-2xl font-bold text-white">
                You & {matchBanner.displayName} matched!
              </h3>
              <p className="text-sm text-zinc-400">
                You can now text, share photos, or start a call in Chat.
              </p>
            </div>
            <div className="flex gap-3">
              <button
                type="button"
                onClick={() => setMatchBanner(null)}
                className="flex-1 min-h-[44px] rounded-full bg-[#1D202A] text-zinc-200 font-semibold text-sm cursor-pointer"
              >
                Keep swiping
              </button>
              <button
                type="button"
                onClick={() => {
                  const target = matchBanner;
                  setMatchBanner(null);
                  void handleOpenChatWithFriend(target);
                }}
                className="flex-1 min-h-[44px] rounded-full bg-white text-zinc-950 font-semibold text-sm cursor-pointer"
              >
                Message
              </button>
            </div>
          </div>
        </div>
      )}

      {searchOpen && (
        <SearchModal
          profiles={[...firestoreProfiles, ...COMMUNITY_PROFILES]}
          liveRooms={socket.liveRooms}
          onClose={() => setSearchOpen(false)}
          onAddFriend={handleSendFriendRequest}
          onJoinRoom={(room) => {
            pushOverlayHistory('live', room.id);
            void requestCallNotificationPermission();
            if (socket.activeRoom?.id === room.id) {
              setLiveExpandNonce((n) => n + 1);
            } else {
              socket.joinRoom(room.id);
            }
          }}
        />
      )}

      {coinsOpen && (
        <CoinsModal
          coins={coins}
          isBoosted={profile.isBoosted}
          onBoostProfile={handleBoostProfile}
          onClose={() => setCoinsOpen(false)}
        />
      )}

      {profileOpen && (
        <ProfileModal
          profile={profile}
          email={firebaseUser.email || ''}
          onClose={() => setProfileOpen(false)}
          onUpdated={(updated) => setProfile(updated)}
        />
      )}

      {isAdmin && adminOpen && (
        <AdminConsoleModal
          adminUid={profile.uid}
          adminEmail={firebaseUser.email || ''}
          allKnownProfiles={allKnownProfiles}
          liveOverview={socket.adminOverview}
          wsAdminError={socket.adminError}
          getIdToken={getFirebaseIdToken}
          onSubscribeAdmin={socket.subscribeAdmin}
          onUnsubscribeAdmin={socket.unsubscribeAdmin}
          onOverviewUpdated={socket.setAdminOverview}
          onClose={() => setAdminOpen(false)}
        />
      )}

      <OfflineIndicator />
    </div>
  );
}

export default function App() {
  return (
    <ErrorBoundary>
      <MainApp />
    </ErrorBoundary>
  );
}
