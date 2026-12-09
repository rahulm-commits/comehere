import React, { useState } from 'react';
import { Radio, Search, UserPlus, X, Zap } from 'lucide-react';
import { LiveRoomInfo, PublicProfile } from '../types';

interface SearchModalProps {
  profiles: PublicProfile[];
  liveRooms: LiveRoomInfo[];
  onClose: () => void;
  onAddFriend: (p: PublicProfile) => Promise<void>;
  onJoinRoom: (room: LiveRoomInfo) => void;
}

export const SearchModal: React.FC<SearchModalProps> = ({
  profiles,
  liveRooms,
  onClose,
  onAddFriend,
  onJoinRoom,
}) => {
  const [queryText, setQueryText] = useState('');
  const q = queryText.trim().toLowerCase();

  const matchingProfiles = profiles.filter(
    (p) =>
      !q ||
      p.displayName.toLowerCase().includes(q) ||
      p.username.toLowerCase().includes(q) ||
      p.location.toLowerCase().includes(q)
  );

  const matchingRooms = liveRooms.filter(
    (r) => !q || r.title.toLowerCase().includes(q)
  );

  return (
    <div className="fixed inset-0 z-50 bg-black/80 backdrop-blur-sm flex items-center justify-center p-4">
      <div className="max-w-lg w-full max-h-[85vh] flex flex-col bg-[#13151C] border border-white/10 rounded-3xl overflow-hidden">
        <div className="p-4 border-b border-white/[0.08] flex items-center gap-3">
          <Search className="w-5 h-5 text-zinc-400 shrink-0" />
          <input
            type="text"
            autoFocus
            value={queryText}
            onChange={(e) => setQueryText(e.target.value)}
            placeholder="Search people, @usernames, or live rooms..."
            className="flex-1 bg-transparent text-sm text-white placeholder:text-zinc-500 focus:outline-none"
          />
          <button
            type="button"
            onClick={onClose}
            className="min-w-[40px] min-h-[40px] rounded-full bg-[#1C1F2A] text-white flex items-center justify-center cursor-pointer"
          >
            <X className="w-4 h-4" />
          </button>
        </div>

        <div className="flex-1 overflow-y-auto p-4 space-y-5">
          {matchingRooms.length > 0 && (
            <div className="space-y-2">
              <p className="text-xs font-semibold text-zinc-400">Live Rooms</p>
              {matchingRooms.map((room) => (
                <button
                  key={room.id}
                  type="button"
                  onClick={() => {
                    onJoinRoom(room);
                    onClose();
                  }}
                  className="w-full p-3 rounded-2xl bg-[#1A1D26] hover:bg-[#232734] flex items-center justify-between gap-3 text-left cursor-pointer"
                >
                  <div className="flex items-center gap-3 min-w-0">
                    <Radio className="w-5 h-5 text-rose-400 shrink-0" />
                    <div className="min-w-0">
                      <p className="text-sm font-bold text-white truncate">{room.title}</p>
                      <p className="text-xs text-zinc-400">
                        {room.participantCount} in room · {room.mode}
                      </p>
                    </div>
                  </div>
                  <span className="px-3 py-1 rounded-full bg-white text-zinc-950 text-xs font-semibold">
                    Join
                  </span>
                </button>
              ))}
            </div>
          )}

          <div className="space-y-2">
            <p className="text-xs font-semibold text-zinc-400">People</p>
            {matchingProfiles.length === 0 ? (
              <p className="text-sm text-zinc-500 py-4 text-center">No matching people found.</p>
            ) : (
              matchingProfiles.slice(0, 12).map((p) => (
                <div
                  key={p.uid}
                  className="p-2.5 rounded-2xl bg-[#181B24] flex items-center justify-between gap-3"
                >
                  <div className="flex items-center gap-3 min-w-0">
                    <img
                      src={p.photoUrl}
                      alt={p.displayName}
                      referrerPolicy="no-referrer"
                      className="w-11 h-11 rounded-full object-cover shrink-0"
                    />
                    <div className="min-w-0">
                      <p className="text-sm font-bold text-white truncate">
                        {p.displayName}, {p.age}
                      </p>
                      <p className="text-xs text-zinc-400 truncate">
                        @{p.username} · {p.location || 'Online'}
                      </p>
                    </div>
                  </div>
                  <button
                    type="button"
                    onClick={() => void onAddFriend(p)}
                    className="min-h-[38px] px-3.5 rounded-full bg-white hover:bg-zinc-200 text-zinc-950 font-semibold text-xs flex items-center gap-1.5 cursor-pointer shrink-0"
                  >
                    <UserPlus className="w-3.5 h-3.5" />
                    <span>Add</span>
                  </button>
                </div>
              ))
            )}
          </div>
        </div>
      </div>
    </div>
  );
};

interface CoinsModalProps {
  coins: number;
  isBoosted: boolean;
  onBoostProfile: () => Promise<void>;
  onClose: () => void;
}

export const CoinsModal: React.FC<CoinsModalProps> = ({
  coins,
  isBoosted,
  onBoostProfile,
  onClose,
}) => {
  const [working, setWorking] = useState(false);

  return (
    <div className="fixed inset-0 z-50 bg-black/75 backdrop-blur-sm flex items-center justify-center p-4">
      <div className="max-w-sm w-full bg-[#13151C] border border-white/10 rounded-3xl p-6 space-y-5">
        <div className="flex items-center justify-between">
          <h3 className="font-display text-xl font-bold text-white">Knect Coins & Boost</h3>
          <button
            type="button"
            onClick={onClose}
            className="min-w-[44px] min-h-[44px] rounded-full bg-[#1C1F2A] text-white flex items-center justify-center cursor-pointer"
          >
            <X className="w-5 h-5" />
          </button>
        </div>

        <div className="p-5 rounded-2xl bg-[#191C26] flex items-center justify-between">
          <div>
            <p className="text-xs text-zinc-400">Available balance</p>
            <p className="font-mono-tabular text-3xl font-bold text-white mt-1">{coins}</p>
          </div>
          <div className="w-12 h-12 rounded-full bg-amber-400 text-zinc-950 font-display font-extrabold text-xl flex items-center justify-center">
            k
          </div>
        </div>

        <p className="text-sm text-zinc-400 leading-relaxed">
          Spend 1 coin to activate HyperSurge and boost your profile card to the top of Discover and Live.
        </p>

        <button
          type="button"
          disabled={working}
          onClick={async () => {
            setWorking(true);
            try {
              await onBoostProfile();
              onClose();
            } finally {
              setWorking(false);
            }
          }}
          className="w-full min-h-[48px] rounded-full bg-gradient-to-r from-[#7239F5] to-[#5B4DF6] text-white font-semibold text-sm flex items-center justify-center gap-2 cursor-pointer"
        >
          <Zap className="w-4 h-4" />
          <span>{isBoosted ? 'HyperSurge Active' : 'Activate Boost (1 coin)'}</span>
        </button>
      </div>
    </div>
  );
};
