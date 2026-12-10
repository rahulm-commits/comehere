export type TabId = 'swipe' | 'chat' | 'reactions' | 'friends' | 'live';

export type SocialPlatform = 'instagram' | 'snapchat' | 'none';

export interface PublicProfile {
  uid: string;
  displayName: string;
  username: string;
  age: number;
  location: string;
  bio: string;
  socialHandle: string;
  socialPlatform: SocialPlatform;
  photoUrl: string;
  photos: string[];
  interests: string[];
  isDiscoverable: boolean;
  isBoosted: boolean;
  isStarter?: boolean;
  createdAt?: unknown;
  updatedAt?: unknown;
}

export interface UserPrivate {
  uid: string;
  email: string;
  coins: number;
  createdAt?: unknown;
  updatedAt?: unknown;
}

export interface SwipeRecord {
  id: string;
  fromUid: string;
  toUid: string;
  direction: 'like' | 'pass';
  createdAt?: unknown;
}

export type ReactionKind = 'message' | 'photo_reaction' | 'added_you' | 'social_share';

export interface ReactionRecord {
  id: string;
  fromUid: string;
  fromName: string;
  fromPhoto: string;
  toUid: string;
  targetPhotoUrl: string;
  kind: ReactionKind;
  message: string;
  emoji: string;
  revealed: boolean;
  status: 'pending' | 'accepted' | 'dismissed';
  createdAt?: unknown;
  updatedAt?: unknown;
}

export interface FriendshipRecord {
  id: string;
  participants: string[];
  requesterId: string;
  recipientId: string;
  status: 'pending' | 'accepted' | 'declined';
  createdAt?: unknown;
  updatedAt?: unknown;
}

export interface ConversationRecord {
  id: string;
  participants: string[];
  lastMessage: string;
  lastSenderId: string;
  createdAt?: unknown;
  updatedAt?: unknown;
}

export interface MessageRecord {
  id: string;
  conversationId: string;
  participants: string[];
  senderId: string;
  text: string;
  mediaUrl: string;
  createdAt?: unknown;
}

export type LiveParticipantRole = 'stage' | 'watcher';

export interface RoomParticipant {
  uid: string;
  displayName: string;
  username: string;
  photoUrl: string;
  role: LiveParticipantRole;
  handRaised: boolean;
  camOn: boolean;
  micOn: boolean;
  screenSharing: boolean;
  audioSharing: boolean;
  joinedAt: number;
}

export interface LiveRoomGameSummary {
  gameId: PlatoGameId;
  status: 'lobby' | 'playing' | 'finished';
  playerCount: number;
}

export interface LiveRoomInfo {
  id: string;
  hostUid: string;
  title: string;
  mode: 'video' | 'audio' | 'screenshare';
  isBoosted: boolean;
  isPrivate?: boolean;
  accessCode?: string;
  createdAt: number;
  participantCount: number;
  participants: RoomParticipant[];
  game?: LiveRoomGameSummary | null;
}

export interface RoomChatMessage {
  id: string;
  uid: string;
  displayName: string;
  photoUrl: string;
  text: string;
  createdAt: number;
}

export interface FloatingReaction {
  id: string;
  uid: string;
  displayName: string;
  emoji: string;
}

export interface IncomingCallInfo {
  callId: string;
  fromUid: string;
  fromName: string;
  fromPhoto: string;
  mode: 'video' | 'audio';
}

export interface RtcSignalMessage {
  fromUid: string;
  fromName: string;
  fromPhoto: string;
  roomId: string | null;
  callId: string | null;
  signalType: 'offer' | 'answer' | 'ice' | 'ready';
  payload: unknown;
}

export interface LiveRoomInvite {
  roomId: string;
  roomTitle: string;
  fromUid: string;
  fromName: string;
  fromPhoto: string;
  isPrivate?: boolean;
  accessCode?: string;
}

export type PlatoGameId =
  | 'carroms'
  | 'ludo'
  | 'ocho'
  | 'chess'
  | 'checkers'
  | 'connect4'
  | 'reversi'
  | 'seabattle'
  | 'dots'
  | 'bankroll'
  | 'wordguess';

export interface PlatoPlayer {
  uid: string;
  displayName: string;
  photoUrl: string;
  isBot: boolean;
  seat: number;
}

export interface PlatoGameState {
  gameId: PlatoGameId;
  roomId: string;
  hostUid: string;
  status: 'lobby' | 'playing' | 'finished';
  minPlayers: number;
  maxPlayers: number;
  players: PlatoPlayer[];
  turnIndex: number;
  winnerUid: string | null;
  winnerName: string | null;
  lastEvent: string;
  data: Record<string, unknown>;
}

