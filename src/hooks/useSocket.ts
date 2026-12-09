import { useCallback, useEffect, useRef, useState } from 'react';
import {
  FloatingReaction,
  IncomingCallInfo,
  LiveRoomInfo,
  LiveRoomInvite,
  PlatoGameId,
  PlatoGameState,
  PublicProfile,
  RoomChatMessage,
  RtcSignalMessage,
} from '../types';

interface SocketCallbacks {
  onPeerJoined?: (roomId: string, participantUid: string) => void;
  onPeerLeft?: (roomId: string, participantUid: string) => void;
  onRtcSignal?: (signal: RtcSignalMessage) => void;
  onPulledUp?: (roomId: string) => void;
  onMovedToWatcher?: (roomId: string) => void;
  onHostMuted?: (roomId: string, muted: boolean) => void;
  onKickedFromRoom?: (roomId: string, reason: string) => void;
  onRoomInvite?: (invite: LiveRoomInvite) => void;
  onCallInvite?: (invite: IncomingCallInfo) => void;
  onCallAccepted?: (fromUid: string, callId: string) => void;
  onCallDeclined?: (fromUid: string, callId: string) => void;
  onCallEnded?: (fromUid: string, callId: string) => void;
  onRoomEnded?: (roomId: string) => void;
}

export function useSocket(profile: PublicProfile | null, callbacks: SocketCallbacks) {
  const wsRef = useRef<WebSocket | null>(null);
  const callbacksRef = useRef(callbacks);
  callbacksRef.current = callbacks;

  const [connected, setConnected] = useState(false);
  const [onlineUids, setOnlineUids] = useState<string[]>([]);
  const [liveRooms, setLiveRooms] = useState<LiveRoomInfo[]>([]);
  const [activeRoom, setActiveRoom] = useState<LiveRoomInfo | null>(null);
  const [roomChat, setRoomChat] = useState<RoomChatMessage[]>([]);
  const [roomGame, setRoomGame] = useState<PlatoGameState | null>(null);
  const [floatingReactions, setFloatingReactions] = useState<FloatingReaction[]>([]);
  const [roomError, setRoomError] = useState<string | null>(null);

  useEffect(() => {
    if (!profile) return;

    let cancelled = false;
    let reconnectTimer: ReturnType<typeof setTimeout> | null = null;

    const connect = () => {
      if (cancelled) return;
      const protocol = window.location.protocol === 'https:' ? 'wss:' : 'ws:';
      const url = `${protocol}//${window.location.host}/ws`;
      const ws = new WebSocket(url);
      wsRef.current = ws;

      ws.onopen = () => {
        if (cancelled) return;
        setConnected(true);
        ws.send(
          JSON.stringify({
            type: 'auth:hello',
            uid: profile.uid,
            displayName: profile.displayName,
            username: profile.username,
            photoUrl: profile.photoUrl,
          })
        );
      };

      ws.onmessage = (event) => {
        let data: Record<string, unknown>;
        try {
          data = JSON.parse(String(event.data));
        } catch {
          return;
        }
        const type = String(data.type || '');

        if (type === 'presence:sync') {
          setOnlineUids(Array.isArray(data.onlineUids) ? (data.onlineUids as string[]) : []);
        } else if (type === 'rooms:sync') {
          setLiveRooms(Array.isArray(data.rooms) ? (data.rooms as LiveRoomInfo[]) : []);
        } else if (type === 'room:joined') {
          setRoomError(null);
          setActiveRoom(data.room as LiveRoomInfo);
          setRoomChat(Array.isArray(data.chat) ? (data.chat as RoomChatMessage[]) : []);
          setRoomGame((data.game as PlatoGameState | null) || null);
        } else if (type === 'room:state') {
          setActiveRoom(data.room as LiveRoomInfo);
        } else if (type === 'game:state') {
          setRoomGame((data.game as PlatoGameState | null) || null);
        } else if (type === 'room:peer-joined') {
          const room = data.room as LiveRoomInfo;
          const participant = data.participant as { uid: string };
          setActiveRoom(room);
          callbacksRef.current.onPeerJoined?.(room.id, participant.uid);
        } else if (type === 'room:peer-left') {
          const room = data.room as LiveRoomInfo;
          const uid = String(data.uid || '');
          setActiveRoom(room);
          callbacksRef.current.onPeerLeft?.(room.id, uid);
        } else if (type === 'room:pulled-up') {
          callbacksRef.current.onPulledUp?.(String(data.roomId || ''));
        } else if (type === 'room:moved-to-watcher') {
          callbacksRef.current.onMovedToWatcher?.(String(data.roomId || ''));
        } else if (type === 'room:host-muted') {
          callbacksRef.current.onHostMuted?.(String(data.roomId || ''), Boolean(data.muted));
        } else if (type === 'room:kicked') {
          const roomId = String(data.roomId || '');
          setActiveRoom(null);
          setRoomChat([]);
          setRoomGame(null);
          callbacksRef.current.onKickedFromRoom?.(
            roomId,
            String(data.reason || 'Removed from live room.')
          );
        } else if (type === 'room:invite') {
          callbacksRef.current.onRoomInvite?.({
            roomId: String(data.roomId || ''),
            roomTitle: String(data.roomTitle || 'Live Room'),
            fromUid: String(data.fromUid || ''),
            fromName: String(data.fromName || 'Friend'),
            fromPhoto: String(data.fromPhoto || ''),
            isPrivate: Boolean(data.isPrivate),
            accessCode: data.accessCode ? String(data.accessCode) : undefined,
          });
        } else if (type === 'room:ended') {
          const roomId = String(data.roomId || '');
          setActiveRoom(null);
          setRoomChat([]);
          setRoomGame(null);
          callbacksRef.current.onRoomEnded?.(roomId);
        } else if (type === 'room:error') {
          setRoomError(String(data.error || 'Could not join live room'));
        } else if (type === 'room:chat') {
          const msg = data.message as RoomChatMessage;
          setRoomChat((prev) => {
            if (prev.some((m) => m.id === msg.id)) return prev;
            return [...prev.slice(-99), msg];
          });
        } else if (type === 'room:reaction') {
          const reaction: FloatingReaction = {
            id: String(data.id),
            uid: String(data.uid),
            displayName: String(data.displayName),
            emoji: String(data.emoji),
          };
          setFloatingReactions((prev) => [...prev.slice(-16), reaction]);
          setTimeout(() => {
            setFloatingReactions((prev) => prev.filter((r) => r.id !== reaction.id));
          }, 2300);
        } else if (type === 'rtc:signal') {
          callbacksRef.current.onRtcSignal?.({
            fromUid: String(data.fromUid),
            fromName: String(data.fromName || ''),
            fromPhoto: String(data.fromPhoto || ''),
            roomId: data.roomId ? String(data.roomId) : null,
            callId: data.callId ? String(data.callId) : null,
            signalType: data.signalType as 'offer' | 'answer' | 'ice' | 'ready',
            payload: data.payload,
          });
        } else if (type === 'call:invite') {
          callbacksRef.current.onCallInvite?.({
            callId: String(data.callId),
            fromUid: String(data.fromUid),
            fromName: String(data.fromName || 'Friend'),
            fromPhoto: String(data.fromPhoto || ''),
            mode: data.mode === 'audio' ? 'audio' : 'video',
          });
        } else if (type === 'call:accept') {
          callbacksRef.current.onCallAccepted?.(String(data.fromUid), String(data.callId));
        } else if (type === 'call:decline') {
          callbacksRef.current.onCallDeclined?.(String(data.fromUid), String(data.callId));
        } else if (type === 'call:end') {
          callbacksRef.current.onCallEnded?.(String(data.fromUid), String(data.callId));
        }
      };

      ws.onclose = () => {
        if (cancelled) return;
        setConnected(false);
        reconnectTimer = setTimeout(connect, 1800);
      };
    };

    connect();

    return () => {
      cancelled = true;
      if (reconnectTimer) clearTimeout(reconnectTimer);
      wsRef.current?.close();
      wsRef.current = null;
    };
  }, [profile?.uid, profile?.displayName, profile?.username, profile?.photoUrl]);

  const send = useCallback((payload: unknown) => {
    if (wsRef.current && wsRef.current.readyState === WebSocket.OPEN) {
      wsRef.current.send(JSON.stringify(payload));
    }
  }, []);

  const createRoom = useCallback(
    (opts: {
      title: string;
      mode: 'video' | 'audio' | 'screenshare';
      isBoosted: boolean;
      isPrivate?: boolean;
      camOn: boolean;
      micOn: boolean;
      screenSharing: boolean;
      audioSharing: boolean;
      initialGame?: PlatoGameId;
    }) => {
      send({ type: 'room:create', ...opts });
    },
    [send]
  );

  const joinRoom = useCallback(
    (roomId: string, code?: string) => {
      send({ type: 'room:join', roomId, code });
    },
    [send]
  );

  const pullUpWatcher = useCallback(
    (targetUid: string) => {
      send({ type: 'room:pull-up', targetUid });
    },
    [send]
  );

  const moveToWatcher = useCallback(
    (targetUid: string) => {
      send({ type: 'room:move-to-watcher', targetUid });
    },
    [send]
  );

  const raiseHand = useCallback(
    (raised: boolean) => {
      send({ type: 'room:raise-hand', raised });
    },
    [send]
  );

  const leaveRoom = useCallback(() => {
    send({ type: 'room:leave' });
    setActiveRoom(null);
    setRoomChat([]);
    setRoomGame(null);
  }, [send]);

  const endRoom = useCallback(
    (roomId: string) => {
      send({ type: 'room:end', roomId });
      setActiveRoom(null);
      setRoomChat([]);
      setRoomGame(null);
    },
    [send]
  );

  const kickParticipant = useCallback(
    (targetUid: string) => {
      send({ type: 'room:kick', targetUid });
    },
    [send]
  );

  const muteParticipant = useCallback(
    (targetUid: string, muted: boolean) => {
      send({ type: 'room:mute-participant', targetUid, muted });
    },
    [send]
  );

  const updateRoomTitle = useCallback(
    (title: string) => {
      send({ type: 'room:update-title', title });
    },
    [send]
  );

  const updateRoomPrivacy = useCallback(
    (isPrivate: boolean) => {
      send({ type: 'room:update-privacy', isPrivate });
    },
    [send]
  );

  const inviteToRoom = useCallback(
    (toUid: string, roomId: string) => {
      send({ type: 'room:invite', toUid, roomId });
    },
    [send]
  );

  const reportRoom = useCallback(
    (roomId: string, reason: string) => {
      send({ type: 'room:report', roomId, reason });
    },
    [send]
  );

  const updateMediaState = useCallback(
    (patch: {
      camOn?: boolean;
      micOn?: boolean;
      screenSharing?: boolean;
      audioSharing?: boolean;
    }) => {
      send({ type: 'room:media-state', ...patch });
    },
    [send]
  );

  const sendRoomChat = useCallback(
    (text: string) => {
      send({ type: 'room:chat', text });
    },
    [send]
  );

  const sendRoomReaction = useCallback(
    (emoji: string) => {
      send({ type: 'room:reaction', emoji });
    },
    [send]
  );

  const sendRtcSignal = useCallback(
    (opts: {
      toUid: string;
      roomId?: string | null;
      callId?: string | null;
      signalType: 'offer' | 'answer' | 'ice' | 'ready';
      payload: unknown;
    }) => {
      send({ type: 'rtc:signal', ...opts });
    },
    [send]
  );

  const sendCallEvent = useCallback(
    (
      eventType: 'call:invite' | 'call:accept' | 'call:decline' | 'call:end',
      toUid: string,
      callId: string,
      mode?: 'video' | 'audio'
    ) => {
      send({ type: eventType, toUid, callId, mode });
    },
    [send]
  );

  const startRoomGame = useCallback(
    (gameId: PlatoGameId, playerUids?: string[]) => {
      send({ type: 'game:start', gameId, playerUids });
    },
    [send]
  );

  const joinGameSeat = useCallback(() => {
    send({ type: 'game:join-seat' });
  }, [send]);

  const assignGamePlayer = useCallback(
    (targetUid: string) => {
      send({ type: 'game:assign-player', targetUid });
    },
    [send]
  );

  const removeGamePlayer = useCallback(
    (targetUid: string) => {
      send({ type: 'game:remove-player', targetUid });
    },
    [send]
  );

  const addGameBot = useCallback(() => {
    send({ type: 'game:add-bot' });
  }, [send]);

  const sendGameAction = useCallback(
    (action: Record<string, unknown>) => {
      send({ type: 'game:action', action });
    },
    [send]
  );

  const resetRoomGame = useCallback(() => {
    send({ type: 'game:reset' });
  }, [send]);

  const closeRoomGame = useCallback(() => {
    send({ type: 'game:close' });
  }, [send]);

  return {
    connected,
    onlineUids,
    liveRooms,
    activeRoom,
    roomChat,
    roomGame,
    floatingReactions,
    roomError,
    setRoomError,
    createRoom,
    joinRoom,
    pullUpWatcher,
    moveToWatcher,
    raiseHand,
    leaveRoom,
    endRoom,
    kickParticipant,
    muteParticipant,
    updateRoomTitle,
    updateRoomPrivacy,
    inviteToRoom,
    reportRoom,
    updateMediaState,
    sendRoomChat,
    sendRoomReaction,
    sendRtcSignal,
    sendCallEvent,
    startRoomGame,
    joinGameSeat,
    assignGamePlayer,
    removeGamePlayer,
    addGameBot,
    sendGameAction,
    resetRoomGame,
    closeRoomGame,
  };
}
