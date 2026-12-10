import express from 'express';
import http from 'http';
import path from 'path';
import { fileURLToPath } from 'url';
import { WebSocketServer, WebSocket } from 'ws';
import {
  addPlatoBot,
  applyPlatoAction,
  assignPlatoPlayer,
  computeBotAction,
  createPlatoGame,
  joinPlatoSeat,
  removePlatoPlayer,
  resetPlatoGame,
  serializeGameForUid,
} from './server/platoGames.ts';
import type { PlatoGameId, PlatoGameState } from './src/types.ts';

const __filename = fileURLToPath(import.meta.url);
const __dirname = path.dirname(__filename);

const PORT = Number(process.env.PORT || 3000);

interface RoomParticipant {
  uid: string;
  displayName: string;
  username: string;
  photoUrl: string;
  role: 'stage' | 'watcher';
  handRaised: boolean;
  camOn: boolean;
  micOn: boolean;
  screenSharing: boolean;
  audioSharing: boolean;
  joinedAt: number;
}

interface RoomChatMessage {
  id: string;
  uid: string;
  displayName: string;
  photoUrl: string;
  text: string;
  createdAt: number;
}

interface LiveRoom {
  id: string;
  hostUid: string;
  title: string;
  mode: 'video' | 'audio' | 'screenshare';
  isBoosted: boolean;
  isPrivate: boolean;
  accessCode: string;
  allowedUids: Set<string>;
  createdAt: number;
  participants: Map<string, RoomParticipant>;
  chat: RoomChatMessage[];
  game: PlatoGameState | null;
  botTimer?: ReturnType<typeof setTimeout> | null;
}

interface ConnectedClient {
  ws: WebSocket;
  uid: string;
  displayName: string;
  username: string;
  photoUrl: string;
  roomId: string | null;
}

const clients = new Map<WebSocket, ConnectedClient>();
const userSockets = new Map<string, Set<WebSocket>>();
const liveRooms = new Map<string, LiveRoom>();

function serializeRoom(room: LiveRoom, includePrivateDetails = false) {
  return {
    id: room.id,
    hostUid: room.hostUid,
    title: room.title,
    mode: room.mode,
    isBoosted: room.isBoosted,
    isPrivate: room.isPrivate,
    ...(includePrivateDetails ? { accessCode: room.accessCode } : {}),
    createdAt: room.createdAt,
    participantCount: room.participants.size,
    participants: Array.from(room.participants.values()),
    game: room.game
      ? {
          gameId: room.game.gameId,
          status: room.game.status,
          playerCount: room.game.players.length,
        }
      : null,
  };
}

function sendJson(ws: WebSocket, payload: unknown) {
  if (ws.readyState === WebSocket.OPEN) {
    ws.send(JSON.stringify(payload));
  }
}

function broadcastAll(payload: unknown) {
  const raw = JSON.stringify(payload);
  for (const client of clients.values()) {
    if (client.ws.readyState === WebSocket.OPEN) {
      client.ws.send(raw);
    }
  }
}

function broadcastRoomsSync() {
  const rooms = Array.from(liveRooms.values())
    .filter((r) => !r.isPrivate)
    .sort((a, b) => {
      if (a.isBoosted !== b.isBoosted) return a.isBoosted ? -1 : 1;
      return b.createdAt - a.createdAt;
    })
    .map((r) => serializeRoom(r, false));
  broadcastAll({ type: 'rooms:sync', rooms });
}

function broadcastPresence() {
  const onlineUsers = Array.from(userSockets.keys());
  broadcastAll({ type: 'presence:sync', onlineUids: onlineUsers });
}

function sendToUser(uid: string, payload: unknown) {
  const sockets = userSockets.get(uid);
  if (!sockets) return;
  const raw = JSON.stringify(payload);
  for (const sock of sockets) {
    if (sock.readyState === WebSocket.OPEN) {
      sock.send(raw);
    }
  }
}

function broadcastToRoom(roomId: string, payload: unknown, excludeUid?: string) {
  const room = liveRooms.get(roomId);
  if (!room) return;
  for (const uid of room.participants.keys()) {
    if (excludeUid && uid === excludeUid) continue;
    sendToUser(uid, payload);
  }
}

function clearRoomBotTimer(room: LiveRoom) {
  if (room.botTimer) {
    clearTimeout(room.botTimer);
    room.botTimer = null;
  }
}

function broadcastRoomGame(room: LiveRoom) {
  for (const uid of room.participants.keys()) {
    sendToUser(uid, {
      type: 'game:state',
      roomId: room.id,
      game: room.game ? serializeGameForUid(room.game, uid) : null,
    });
  }
}

function scheduleBotMoveIfNeeded(room: LiveRoom) {
  clearRoomBotTimer(room);
  if (!room.game || room.game.status !== 'playing') return;
  const activePlayer = room.game.players[room.game.turnIndex];
  if (!activePlayer || !activePlayer.isBot) return;

  const botDelayMs = room.game.gameId === 'carroms' ? 1350 : 700;
  room.botTimer = setTimeout(() => {
    room.botTimer = null;
    if (liveRooms.get(room.id) !== room) return;
    if (!room.game || room.game.status !== 'playing') return;
    const current = room.game.players[room.game.turnIndex];
    if (!current || current.uid !== activePlayer.uid) return;

    const action = computeBotAction(room.game);
    if (!action) return;
    const changed = applyPlatoAction(room.game, current.uid, action);
    if (changed) {
      broadcastRoomGame(room);
      if (room.game.status !== 'playing') {
        broadcastRoomsSync();
      }
      scheduleBotMoveIfNeeded(room);
    }
  }, botDelayMs);
}

function leaveCurrentRoom(client: ConnectedClient) {
  if (!client.roomId) return;
  const roomId = client.roomId;
  const room = liveRooms.get(roomId);
  client.roomId = null;

  if (!room) return;
  room.participants.delete(client.uid);

  if (room.participants.size === 0) {
    clearRoomBotTimer(room);
    liveRooms.delete(roomId);
  } else {
    if (room.hostUid === client.uid) {
      const nextStage = Array.from(room.participants.values()).find((p) => p.role === 'stage');
      const nextHost = nextStage || room.participants.values().next().value;
      if (nextHost) {
        room.hostUid = nextHost.uid;
        nextHost.role = 'stage';
        if (room.game) room.game.hostUid = nextHost.uid;
      }
    }
    if (room.game && removePlatoPlayer(room.game, client.uid)) {
      broadcastRoomGame(room);
      scheduleBotMoveIfNeeded(room);
    }
    broadcastToRoom(roomId, {
      type: 'room:peer-left',
      roomId,
      uid: client.uid,
      room: serializeRoom(room, true),
    });
  }
  broadcastRoomsSync();
}

async function startServer() {
  const app = express();
  app.use(express.json({ limit: '1mb' }));
  app.use((_req, res, next) => {
    res.setHeader('Permissions-Policy', 'camera=*, microphone=*, display-capture=*');
    next();
  });

  app.get('/api/health', (_req, res) => {
    res.json({
      ok: true,
      onlineUsers: userSockets.size,
      activeRooms: liveRooms.size,
    });
  });

  app.get('/api/rooms', (_req, res) => {
    const rooms = Array.from(liveRooms.values())
      .filter((r) => !r.isPrivate)
      .map((r) => serializeRoom(r, false));
    res.json({ rooms });
  });

  const server = http.createServer(app);
  const wss = new WebSocketServer({ noServer: true });

  server.on('upgrade', (req, socket, head) => {
    const pathname = (req.url || '').split('?')[0];
    if (pathname === '/ws') {
      wss.handleUpgrade(req, socket, head, (ws) => {
        wss.emit('connection', ws, req);
      });
    }
  });

  wss.on('connection', (ws) => {
    ws.on('message', (rawData) => {
      let msg: Record<string, unknown>;
      try {
        msg = JSON.parse(rawData.toString());
      } catch {
        return;
      }

      const type = String(msg.type || '');

      if (type === 'auth:hello') {
        const uid = String(msg.uid || '').slice(0, 128);
        if (!uid) return;
        const displayName = String(msg.displayName || 'User').slice(0, 60);
        const username = String(msg.username || 'user').slice(0, 32);
        const photoUrl = String(msg.photoUrl || '').slice(0, 350000);

        const existingClient = clients.get(ws);
        if (existingClient && existingClient.uid !== uid) {
          userSockets.get(existingClient.uid)?.delete(ws);
        }

        const client: ConnectedClient = {
          ws,
          uid,
          displayName,
          username,
          photoUrl,
          roomId: existingClient?.roomId || null,
        };
        clients.set(ws, client);

        if (!userSockets.has(uid)) {
          userSockets.set(uid, new Set());
        }
        userSockets.get(uid)!.add(ws);

        broadcastPresence();
        sendJson(ws, {
          type: 'rooms:sync',
          rooms: Array.from(liveRooms.values())
            .filter((r) => !r.isPrivate)
            .sort((a, b) => (a.isBoosted === b.isBoosted ? b.createdAt - a.createdAt : a.isBoosted ? -1 : 1))
            .map((r) => serializeRoom(r, false)),
        });
        return;
      }

      const client = clients.get(ws);
      if (!client) return;

      if (type === 'room:create') {
        leaveCurrentRoom(client);
        const roomId = `room_${Date.now()}_${Math.random().toString(36).slice(2, 8)}`;
        const title = String(msg.title || `${client.displayName}'s Live`).trim().slice(0, 80) || `${client.displayName}'s Live`;
        const modeRaw = String(msg.mode || 'video');
        const mode: 'video' | 'audio' | 'screenshare' =
          modeRaw === 'audio' || modeRaw === 'screenshare' ? modeRaw : 'video';
        const isBoosted = Boolean(msg.isBoosted);
        const isPrivate = Boolean(msg.isPrivate);
        const accessCode = Math.random().toString(36).slice(2, 10);
        const camOn = msg.camOn !== undefined ? Boolean(msg.camOn) : mode === 'video';
        const micOn = msg.micOn !== undefined ? Boolean(msg.micOn) : true;
        const screenSharing = Boolean(msg.screenSharing);
        const audioSharing = Boolean(msg.audioSharing);
        const initialGame = msg.initialGame ? (String(msg.initialGame) as PlatoGameId) : null;

        const room: LiveRoom = {
          id: roomId,
          hostUid: client.uid,
          title,
          mode,
          isBoosted: isPrivate ? false : isBoosted,
          isPrivate,
          accessCode,
          allowedUids: new Set([client.uid]),
          createdAt: Date.now(),
          participants: new Map(),
          chat: [],
          game: null,
          botTimer: null,
        };

        const hostParticipant: RoomParticipant = {
          uid: client.uid,
          displayName: client.displayName,
          username: client.username,
          photoUrl: client.photoUrl,
          role: 'stage',
          handRaised: false,
          camOn,
          micOn,
          screenSharing,
          audioSharing,
          joinedAt: Date.now(),
        };
        room.participants.set(client.uid, hostParticipant);

        if (initialGame) {
          const validGames: PlatoGameId[] = [
            'carroms',
            'ludo',
            'ocho',
            'chess',
            'checkers',
            'connect4',
            'reversi',
            'seabattle',
            'dots',
            'bankroll',
            'wordguess',
          ];
          if (validGames.includes(initialGame)) {
            room.game = createPlatoGame(
              initialGame,
              {
                roomId,
                hostUid: client.uid,
                participants: [hostParticipant],
              },
              client.uid
            );
          }
        }

        liveRooms.set(roomId, room);
        client.roomId = roomId;

        sendJson(ws, {
          type: 'room:joined',
          room: serializeRoom(room, true),
          chat: room.chat,
          game: room.game ? serializeGameForUid(room.game, client.uid) : null,
        });
        broadcastRoomsSync();
        return;
      }

      if (type === 'room:join') {
        const roomId = String(msg.roomId || '');
        const code = String(msg.code || '');
        const room = liveRooms.get(roomId);
        if (!room) {
          sendJson(ws, { type: 'room:error', error: 'This live room has ended.' });
          return;
        }
        if (room.isPrivate) {
          const isAuthorized =
            room.hostUid === client.uid ||
            room.allowedUids.has(client.uid) ||
            room.participants.has(client.uid) ||
            (Boolean(code) && code === room.accessCode);
          if (!isAuthorized) {
            sendJson(ws, {
              type: 'room:error',
              error: 'This live is private. Ask the host for an invite or private link.',
            });
            return;
          }
          room.allowedUids.add(client.uid);
        }
        if (client.roomId && client.roomId !== roomId) {
          leaveCurrentRoom(client);
        }

        // Watchers always join with audio & video OFF by default
        const participant: RoomParticipant = {
          uid: client.uid,
          displayName: client.displayName,
          username: client.username,
          photoUrl: client.photoUrl,
          role: 'watcher',
          handRaised: false,
          camOn: false,
          micOn: false,
          screenSharing: false,
          audioSharing: false,
          joinedAt: Date.now(),
        };
        room.participants.set(client.uid, participant);
        client.roomId = roomId;

        sendJson(ws, {
          type: 'room:joined',
          room: serializeRoom(room, true),
          chat: room.chat,
          game: room.game ? serializeGameForUid(room.game, client.uid) : null,
        });
        broadcastToRoom(
          roomId,
          {
            type: 'room:peer-joined',
            roomId,
            participant,
            room: serializeRoom(room, true),
          },
          client.uid
        );
        broadcastRoomsSync();
        return;
      }

      if (type === 'room:pull-up') {
        const roomId = client.roomId;
        const targetUid = String(msg.targetUid || '');
        if (!roomId || !targetUid) return;
        const room = liveRooms.get(roomId);
        if (!room || room.hostUid !== client.uid) return;
        const target = room.participants.get(targetUid);
        if (!target) return;

        target.role = 'stage';
        target.handRaised = false;
        broadcastToRoom(roomId, {
          type: 'room:state',
          roomId,
          room: serializeRoom(room, true),
        });
        sendToUser(targetUid, {
          type: 'room:pulled-up',
          roomId,
        });
        broadcastRoomsSync();
        return;
      }

      if (type === 'room:move-to-watcher') {
        const roomId = client.roomId;
        const targetUid = String(msg.targetUid || client.uid);
        if (!roomId) return;
        const room = liveRooms.get(roomId);
        if (!room) return;
        if (targetUid !== client.uid && room.hostUid !== client.uid) return;
        if (targetUid === room.hostUid) return;
        const target = room.participants.get(targetUid);
        if (!target) return;

        target.role = 'watcher';
        target.handRaised = false;
        target.camOn = false;
        target.micOn = false;
        target.screenSharing = false;
        target.audioSharing = false;

        broadcastToRoom(roomId, {
          type: 'room:state',
          roomId,
          room: serializeRoom(room, true),
        });
        sendToUser(targetUid, {
          type: 'room:moved-to-watcher',
          roomId,
        });
        broadcastRoomsSync();
        return;
      }

      if (type === 'room:raise-hand') {
        const roomId = client.roomId;
        if (!roomId) return;
        const room = liveRooms.get(roomId);
        const participant = room?.participants.get(client.uid);
        if (!room || !participant || participant.role !== 'watcher') return;

        participant.handRaised = Boolean(msg.raised);
        broadcastToRoom(roomId, {
          type: 'room:state',
          roomId,
          room: serializeRoom(room, true),
        });
        return;
      }

      if (type === 'room:leave') {
        leaveCurrentRoom(client);
        return;
      }

      if (type === 'room:end') {
        const roomId = String(msg.roomId || client.roomId || '');
        const room = liveRooms.get(roomId);
        if (!room || room.hostUid !== client.uid) return;
        clearRoomBotTimer(room);
        broadcastToRoom(roomId, { type: 'room:ended', roomId });
        for (const c of clients.values()) {
          if (c.roomId === roomId) c.roomId = null;
        }
        liveRooms.delete(roomId);
        broadcastRoomsSync();
        return;
      }

      if (type === 'room:kick') {
        const roomId = client.roomId;
        const targetUid = String(msg.targetUid || '');
        if (!roomId || !targetUid) return;
        const room = liveRooms.get(roomId);
        if (!room) return;

        if (targetUid === client.uid) {
          leaveCurrentRoom(client);
          return;
        }

        if (room.hostUid !== client.uid) return;
        if (!room.participants.has(targetUid)) return;

        room.participants.delete(targetUid);
        room.allowedUids.delete(targetUid);
        for (const c of clients.values()) {
          if (c.uid === targetUid && c.roomId === roomId) {
            c.roomId = null;
          }
        }
        if (room.game && removePlatoPlayer(room.game, targetUid)) {
          broadcastRoomGame(room);
          scheduleBotMoveIfNeeded(room);
        }
        sendToUser(targetUid, {
          type: 'room:kicked',
          roomId,
          reason: 'You were removed from the live room.',
        });
        broadcastToRoom(roomId, {
          type: 'room:peer-left',
          roomId,
          uid: targetUid,
          room: serializeRoom(room, true),
        });
        broadcastRoomsSync();
        return;
      }

      if (type === 'room:mute-participant') {
        const roomId = client.roomId;
        const targetUid = String(msg.targetUid || '');
        if (!roomId || !targetUid) return;
        const room = liveRooms.get(roomId);
        if (!room || room.hostUid !== client.uid || targetUid === client.uid) return;
        const target = room.participants.get(targetUid);
        if (!target) return;

        const muted = Boolean(msg.muted);
        target.micOn = !muted;
        broadcastToRoom(roomId, {
          type: 'room:state',
          roomId,
          room: serializeRoom(room, true),
        });
        sendToUser(targetUid, {
          type: 'room:host-muted',
          roomId,
          muted,
        });
        broadcastRoomsSync();
        return;
      }

      if (type === 'room:update-title') {
        const roomId = client.roomId;
        if (!roomId) return;
        const room = liveRooms.get(roomId);
        if (!room || room.hostUid !== client.uid) return;
        const nextTitle = String(msg.title || '').trim().slice(0, 80);
        if (!nextTitle) return;

        room.title = nextTitle;
        broadcastToRoom(roomId, {
          type: 'room:state',
          roomId,
          room: serializeRoom(room, true),
        });
        broadcastRoomsSync();
        return;
      }

      if (type === 'room:update-privacy') {
        const roomId = client.roomId;
        if (!roomId) return;
        const room = liveRooms.get(roomId);
        if (!room || room.hostUid !== client.uid) return;

        room.isPrivate = Boolean(msg.isPrivate);
        for (const uid of room.participants.keys()) {
          room.allowedUids.add(uid);
        }
        broadcastToRoom(roomId, {
          type: 'room:state',
          roomId,
          room: serializeRoom(room, true),
        });
        broadcastRoomsSync();
        return;
      }

      if (type === 'room:invite') {
        const roomId = String(msg.roomId || client.roomId || '');
        const toUid = String(msg.toUid || '');
        if (!roomId || !toUid) return;
        const room = liveRooms.get(roomId);
        if (!room) return;

        room.allowedUids.add(toUid);
        sendToUser(toUid, {
          type: 'room:invite',
          roomId: room.id,
          roomTitle: room.title,
          fromUid: client.uid,
          fromName: client.displayName,
          fromPhoto: client.photoUrl,
          isPrivate: room.isPrivate,
          accessCode: room.isPrivate ? room.accessCode : undefined,
        });
        return;
      }

      if (type === 'room:report') {
        const roomId = String(msg.roomId || client.roomId || '');
        const reason = String(msg.reason || 'Inappropriate content').trim().slice(0, 120);
        if (!roomId) return;
        console.log(`[LiveReport] room=${roomId} by=${client.uid} reason="${reason}"`);
        sendJson(ws, { type: 'room:reported', roomId });
        return;
      }

      if (type === 'room:media-state') {
        const roomId = client.roomId;
        if (!roomId) return;
        const room = liveRooms.get(roomId);
        const participant = room?.participants.get(client.uid);
        if (!room || !participant) return;

        if (participant.role === 'watcher') {
          participant.camOn = false;
          participant.micOn = false;
          participant.screenSharing = false;
          participant.audioSharing = false;
        } else {
          if (msg.camOn !== undefined) participant.camOn = Boolean(msg.camOn);
          if (msg.micOn !== undefined) participant.micOn = Boolean(msg.micOn);
          if (msg.screenSharing !== undefined) participant.screenSharing = Boolean(msg.screenSharing);
          if (msg.audioSharing !== undefined) participant.audioSharing = Boolean(msg.audioSharing);
        }

        broadcastToRoom(roomId, {
          type: 'room:state',
          roomId,
          room: serializeRoom(room, true),
        });
        broadcastRoomsSync();
        return;
      }

      if (type === 'room:chat') {
        const roomId = client.roomId;
        if (!roomId) return;
        const room = liveRooms.get(roomId);
        if (!room) return;
        const text = String(msg.text || '').trim().slice(0, 300);
        if (!text) return;

        const chatMsg: RoomChatMessage = {
          id: `${Date.now()}_${Math.random().toString(36).slice(2, 7)}`,
          uid: client.uid,
          displayName: client.displayName,
          photoUrl: client.photoUrl,
          text,
          createdAt: Date.now(),
        };
        room.chat.push(chatMsg);
        if (room.chat.length > 100) room.chat.shift();

        broadcastToRoom(roomId, {
          type: 'room:chat',
          roomId,
          message: chatMsg,
        });
        return;
      }

      if (type === 'room:reaction') {
        const roomId = client.roomId;
        if (!roomId) return;
        const emoji = String(msg.emoji || '🔥').slice(0, 12);
        broadcastToRoom(roomId, {
          type: 'room:reaction',
          roomId,
          uid: client.uid,
          displayName: client.displayName,
          emoji,
          id: `${Date.now()}_${Math.random().toString(36).slice(2, 6)}`,
        });
        return;
      }

      if (type === 'game:start') {
        const roomId = client.roomId;
        if (!roomId) return;
        const room = liveRooms.get(roomId);
        if (!room) return;
        const gameId = String(msg.gameId || '') as PlatoGameId;
        const validGames: PlatoGameId[] = [
          'carroms',
          'ludo',
          'ocho',
          'chess',
          'checkers',
          'connect4',
          'reversi',
          'seabattle',
          'dots',
          'bankroll',
          'wordguess',
        ];
        if (!validGames.includes(gameId)) return;

        const selectedPlayerUids =
          room.hostUid === client.uid && Array.isArray(msg.playerUids)
            ? msg.playerUids.map((u) => String(u)).filter(Boolean)
            : undefined;

        clearRoomBotTimer(room);
        room.game = createPlatoGame(
          gameId,
          {
            roomId: room.id,
            hostUid: room.hostUid,
            participants: Array.from(room.participants.values()),
          },
          client.uid,
          selectedPlayerUids
        );
        broadcastRoomGame(room);
        broadcastToRoom(roomId, {
          type: 'room:state',
          roomId,
          room: serializeRoom(room, true),
        });
        broadcastRoomsSync();
        scheduleBotMoveIfNeeded(room);
        return;
      }

      if (type === 'game:join-seat') {
        const roomId = client.roomId;
        if (!roomId) return;
        const room = liveRooms.get(roomId);
        const participant = room?.participants.get(client.uid);
        if (!room || !room.game || !participant) return;

        joinPlatoSeat(room.game, participant);
        broadcastRoomGame(room);
        broadcastToRoom(roomId, {
          type: 'room:state',
          roomId,
          room: serializeRoom(room, true),
        });
        broadcastRoomsSync();
        scheduleBotMoveIfNeeded(room);
        return;
      }

      if (type === 'game:assign-player') {
        const roomId = client.roomId;
        const targetUid = String(msg.targetUid || '');
        if (!roomId || !targetUid) return;
        const room = liveRooms.get(roomId);
        if (!room || !room.game || room.hostUid !== client.uid) return;
        const participant = room.participants.get(targetUid);
        if (!participant) return;

        if (assignPlatoPlayer(room.game, participant)) {
          broadcastRoomGame(room);
          broadcastToRoom(roomId, {
            type: 'room:state',
            roomId,
            room: serializeRoom(room, true),
          });
          broadcastRoomsSync();
          scheduleBotMoveIfNeeded(room);
        }
        return;
      }

      if (type === 'game:remove-player') {
        const roomId = client.roomId;
        const targetUid = String(msg.targetUid || '');
        if (!roomId || !targetUid) return;
        const room = liveRooms.get(roomId);
        if (!room || !room.game) return;
        if (room.hostUid !== client.uid && targetUid !== client.uid) return;

        if (removePlatoPlayer(room.game, targetUid)) {
          broadcastRoomGame(room);
          broadcastToRoom(roomId, {
            type: 'room:state',
            roomId,
            room: serializeRoom(room, true),
          });
          broadcastRoomsSync();
          scheduleBotMoveIfNeeded(room);
        }
        return;
      }

      if (type === 'game:add-bot') {
        const roomId = client.roomId;
        if (!roomId) return;
        const room = liveRooms.get(roomId);
        if (!room || !room.game) return;

        addPlatoBot(room.game);
        broadcastRoomGame(room);
        broadcastToRoom(roomId, {
          type: 'room:state',
          roomId,
          room: serializeRoom(room, true),
        });
        broadcastRoomsSync();
        scheduleBotMoveIfNeeded(room);
        return;
      }

      if (type === 'game:action') {
        const roomId = client.roomId;
        if (!roomId) return;
        const room = liveRooms.get(roomId);
        if (!room || !room.game) return;
        const action =
          msg.action && typeof msg.action === 'object'
            ? (msg.action as Record<string, unknown>)
            : {};

        const changed = applyPlatoAction(room.game, client.uid, action);
        if (changed) {
          broadcastRoomGame(room);
          if (room.game.status !== 'playing') {
            broadcastRoomsSync();
          }
          scheduleBotMoveIfNeeded(room);
        }
        return;
      }

      if (type === 'game:reset') {
        const roomId = client.roomId;
        if (!roomId) return;
        const room = liveRooms.get(roomId);
        if (!room || !room.game) return;

        clearRoomBotTimer(room);
        resetPlatoGame(room.game);
        broadcastRoomGame(room);
        broadcastRoomsSync();
        scheduleBotMoveIfNeeded(room);
        return;
      }

      if (type === 'game:close') {
        const roomId = client.roomId;
        if (!roomId) return;
        const room = liveRooms.get(roomId);
        if (!room) return;
        clearRoomBotTimer(room);
        room.game = null;
        broadcastRoomGame(room);
        broadcastToRoom(roomId, {
          type: 'room:state',
          roomId,
          room: serializeRoom(room, true),
        });
        broadcastRoomsSync();
        return;
      }

      if (type === 'rtc:signal') {
        const toUid = String(msg.toUid || '');
        if (!toUid) return;
        sendToUser(toUid, {
          type: 'rtc:signal',
          fromUid: client.uid,
          fromName: client.displayName,
          fromPhoto: client.photoUrl,
          roomId: msg.roomId || null,
          callId: msg.callId || null,
          signalType: msg.signalType,
          payload: msg.payload,
        });
        return;
      }

      if (type === 'call:invite' || type === 'call:accept' || type === 'call:decline' || type === 'call:end') {
        const toUid = String(msg.toUid || '');
        if (!toUid) return;
        sendToUser(toUid, {
          type,
          fromUid: client.uid,
          fromName: client.displayName,
          fromPhoto: client.photoUrl,
          callId: msg.callId,
          mode: msg.mode || 'video',
        });
        return;
      }
    });

    ws.on('close', () => {
      const client = clients.get(ws);
      if (!client) return;
      leaveCurrentRoom(client);
      const socks = userSockets.get(client.uid);
      if (socks) {
        socks.delete(ws);
        if (socks.size === 0) {
          userSockets.delete(client.uid);
        }
      }
      clients.delete(ws);
      broadcastPresence();
    });
  });

  if (process.env.NODE_ENV !== 'production') {
    const { createServer: createViteServer } = await import('vite');
    const vite = await createViteServer({
      server: {
        middlewareMode: true,
        ws: { server },
        hmr: process.env.DISABLE_HMR !== 'true',
        watch: process.env.DISABLE_HMR === 'true' ? null : {},
        allowedHosts: true,
      },
      appType: 'spa',
    });
    app.use(vite.middlewares);
  } else {
    const distPath = path.resolve(__dirname, 'dist');
    app.use(express.static(distPath));
    app.get('*', (_req, res) => {
      res.sendFile(path.join(distPath, 'index.html'));
    });
  }

  server.listen(PORT, '0.0.0.0', () => {
    console.log(`Knect server listening on http://0.0.0.0:${PORT}`);
  });
}

startServer().catch((err) => {
  console.error('Failed to start server:', err);
  process.exit(1);
});
