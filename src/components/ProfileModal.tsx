import React, { useState } from 'react';
import { signOut } from 'firebase/auth';
import { doc, serverTimestamp, updateDoc } from 'firebase/firestore';
import { Camera, Check, Eye, EyeOff, LogOut, Plus, Trash2, X } from 'lucide-react';
import {
  auth,
  compressImageFileToDataUrl,
  db,
  handleFirestoreError,
  OperationType,
} from '../lib/firebase';
import { PublicProfile, SocialPlatform } from '../types';
import { PWAInstallButton } from './PWAInstallButton';

interface ProfileModalProps {
  profile: PublicProfile;
  email: string;
  onClose: () => void;
  onUpdated: (updated: PublicProfile) => void;
}

export const ProfileModal: React.FC<ProfileModalProps> = ({
  profile,
  email,
  onClose,
  onUpdated,
}) => {
  const [displayName, setDisplayName] = useState(profile.displayName);
  const [username, setUsername] = useState(profile.username);
  const [age, setAge] = useState(profile.age);
  const [location, setLocation] = useState(profile.location);
  const [bio, setBio] = useState(profile.bio);
  const [socialPlatform, setSocialPlatform] = useState<SocialPlatform>(profile.socialPlatform);
  const [socialHandle, setSocialHandle] = useState(profile.socialHandle);
  const [photos, setPhotos] = useState<string[]>(
    profile.photos.length > 0 ? profile.photos : [profile.photoUrl]
  );
  const [isDiscoverable, setIsDiscoverable] = useState(profile.isDiscoverable);
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [savedNotice, setSavedNotice] = useState(false);

  const handleAddPhoto = async (e: React.ChangeEvent<HTMLInputElement>) => {
    const file = e.target.files?.[0];
    if (!file || photos.length >= 5) return;
    try {
      const compressed = await compressImageFileToDataUrl(file);
      setPhotos((prev) => [...prev, compressed].slice(0, 5));
    } catch {
      setError('Could not process selected photo.');
    }
  };

  const handleRemovePhoto = (index: number) => {
    if (photos.length <= 1) return;
    setPhotos((prev) => prev.filter((_, i) => i !== index));
  };

  const handleSave = async (e: React.FormEvent) => {
    e.preventDefault();
    const cleanName = displayName.trim().slice(0, 60);
    const cleanUser = username.trim().replace(/[^a-zA-Z0-9_.-]/g, '').slice(0, 32);
    if (!cleanName || cleanUser.length < 2) {
      setError('Display name and username (2+ chars) are required.');
      return;
    }

    setSaving(true);
    setError(null);
    const updatedFields = {
      displayName: cleanName,
      username: cleanUser,
      age: Math.min(99, Math.max(18, Number(age) || 21)),
      location: location.trim().slice(0, 80),
      bio: bio.trim().slice(0, 300),
      socialHandle: socialHandle.trim().slice(0, 50),
      socialPlatform: socialHandle.trim() ? socialPlatform : ('none' as SocialPlatform),
      photoUrl: photos[0] || profile.photoUrl,
      photos,
      interests: profile.interests,
      isDiscoverable,
      isBoosted: profile.isBoosted,
      updatedAt: serverTimestamp(),
    };

    try {
      await updateDoc(doc(db, 'publicProfiles', profile.uid), updatedFields);
      onUpdated({
        ...profile,
        ...updatedFields,
      });
      setSavedNotice(true);
      setTimeout(() => setSavedNotice(false), 2000);
    } catch (err) {
      handleFirestoreError(err, OperationType.UPDATE, `publicProfiles/${profile.uid}`);
    } finally {
      setSaving(false);
    }
  };

  const handleSignOut = async () => {
    await signOut(auth);
  };

  return (
    <div className="fixed inset-0 z-50 bg-black/75 backdrop-blur-sm flex items-center justify-center p-4">
      <div className="max-w-lg w-full max-h-[90vh] overflow-y-auto bg-[#13151C] border border-white/10 rounded-3xl p-6 space-y-5">
        <div className="flex items-center justify-between">
          <div>
            <h2 className="font-display text-xl font-bold text-white">Your Profile</h2>
            <p className="text-xs text-zinc-400">{email}</p>
          </div>
          <button
            type="button"
            onClick={onClose}
            aria-label="Close profile"
            className="min-w-[44px] min-h-[44px] rounded-full bg-[#1C1F2A] text-zinc-200 flex items-center justify-center hover:bg-[#252938] cursor-pointer"
          >
            <X className="w-5 h-5" />
          </button>
        </div>

        <form onSubmit={handleSave} className="space-y-4">
          <div className="space-y-2">
            <span className="text-xs font-medium text-zinc-300">
              Photos ({photos.length}/5) — first photo is your primary card
            </span>
            <div className="flex items-center gap-2.5 overflow-x-auto no-scrollbar pb-1">
              {photos.map((src, idx) => (
                <div
                  key={`${idx}-${src.slice(0, 24)}`}
                  className="relative w-20 h-24 rounded-2xl overflow-hidden bg-[#1D202A] shrink-0"
                >
                  <img
                    src={src}
                    alt={`Photo ${idx + 1}`}
                    referrerPolicy="no-referrer"
                    className="w-full h-full object-cover"
                  />
                  {photos.length > 1 && (
                    <button
                      type="button"
                      onClick={() => handleRemovePhoto(idx)}
                      aria-label="Remove photo"
                      className="absolute top-1 right-1 w-6 h-6 rounded-full bg-black/70 text-white flex items-center justify-center hover:bg-rose-600 cursor-pointer"
                    >
                      <Trash2 className="w-3.5 h-3.5" />
                    </button>
                  )}
                </div>
              ))}
              {photos.length < 5 && (
                <label className="w-20 h-24 rounded-2xl border border-dashed border-white/20 bg-[#1A1D26] hover:bg-[#222632] flex flex-col items-center justify-center gap-1 text-xs text-zinc-300 shrink-0 cursor-pointer">
                  <Plus className="w-5 h-5" />
                  <span>Add</span>
                  <input
                    type="file"
                    accept="image/*"
                    onChange={handleAddPhoto}
                    className="hidden"
                  />
                </label>
              )}
            </div>
          </div>

          <div className="grid grid-cols-2 gap-3">
            <label className="block space-y-1">
              <span className="text-xs font-medium text-zinc-300">Display Name</span>
              <input
                type="text"
                required
                maxLength={60}
                value={displayName}
                onChange={(e) => setDisplayName(e.target.value)}
                className="w-full min-h-[44px] px-3 rounded-xl bg-[#1A1D26] border border-white/10 text-sm text-white focus:outline-none focus:border-violet-500"
              />
            </label>
            <label className="block space-y-1">
              <span className="text-xs font-medium text-zinc-300">Username</span>
              <input
                type="text"
                required
                maxLength={32}
                value={username}
                onChange={(e) => setUsername(e.target.value)}
                className="w-full min-h-[44px] px-3 rounded-xl bg-[#1A1D26] border border-white/10 text-sm text-white focus:outline-none focus:border-violet-500"
              />
            </label>
            <label className="block space-y-1">
              <span className="text-xs font-medium text-zinc-300">Age</span>
              <input
                type="number"
                min={18}
                max={99}
                value={age}
                onChange={(e) => setAge(Number(e.target.value))}
                className="w-full min-h-[44px] px-3 rounded-xl bg-[#1A1D26] border border-white/10 text-sm text-white focus:outline-none focus:border-violet-500"
              />
            </label>
            <label className="block space-y-1">
              <span className="text-xs font-medium text-zinc-300">Location</span>
              <input
                type="text"
                maxLength={80}
                value={location}
                onChange={(e) => setLocation(e.target.value)}
                className="w-full min-h-[44px] px-3 rounded-xl bg-[#1A1D26] border border-white/10 text-sm text-white focus:outline-none focus:border-violet-500"
              />
            </label>
          </div>

          <label className="block space-y-1">
            <span className="text-xs font-medium text-zinc-300">Bio</span>
            <textarea
              rows={2}
              maxLength={300}
              value={bio}
              onChange={(e) => setBio(e.target.value)}
              className="w-full p-3 rounded-xl bg-[#1A1D26] border border-white/10 text-sm text-white focus:outline-none focus:border-violet-500 resize-none"
            />
          </label>

          <div className="grid grid-cols-3 gap-3">
            <label className="block space-y-1">
              <span className="text-xs font-medium text-zinc-300">Social</span>
              <select
                value={socialPlatform}
                onChange={(e) => setSocialPlatform(e.target.value as SocialPlatform)}
                className="w-full min-h-[44px] px-3 rounded-xl bg-[#1A1D26] border border-white/10 text-sm text-white"
              >
                <option value="instagram">Instagram</option>
                <option value="snapchat">Snapchat</option>
                <option value="none">None</option>
              </select>
            </label>
            <label className="col-span-2 block space-y-1">
              <span className="text-xs font-medium text-zinc-300">Handle</span>
              <input
                type="text"
                maxLength={50}
                value={socialHandle}
                onChange={(e) => setSocialHandle(e.target.value)}
                placeholder="@handle"
                className="w-full min-h-[44px] px-3 rounded-xl bg-[#1A1D26] border border-white/10 text-sm text-white"
              />
            </label>
          </div>

          <button
            type="button"
            onClick={() => setIsDiscoverable((v) => !v)}
            className="w-full min-h-[44px] px-4 rounded-2xl bg-[#1A1D26] flex items-center justify-between text-sm text-zinc-200 cursor-pointer"
          >
            <span className="flex items-center gap-2.5">
              {isDiscoverable ? <Eye className="w-4 h-4 text-emerald-400" /> : <EyeOff className="w-4 h-4 text-zinc-400" />}
              <span>Show me in Discover & Fast Add</span>
            </span>
            <span className="text-xs font-semibold text-zinc-400">
              {isDiscoverable ? 'Visible' : 'Hidden'}
            </span>
          </button>

          <PWAInstallButton variant="row" />

          {error && <p className="text-sm text-rose-400">{error}</p>}

          <div className="flex items-center gap-3 pt-2">
            <button
              type="submit"
              disabled={saving}
              className="flex-1 min-h-[46px] rounded-full bg-white text-zinc-950 font-semibold text-sm flex items-center justify-center gap-2 hover:bg-zinc-200 transition-colors cursor-pointer"
            >
              {savedNotice ? (
                <>
                  <Check className="w-4 h-4" />
                  <span>Saved</span>
                </>
              ) : (
                <span>{saving ? 'Saving...' : 'Save Changes'}</span>
              )}
            </button>
            <button
              type="button"
              onClick={handleSignOut}
              className="min-h-[46px] px-4 rounded-full bg-[#1F222E] text-rose-300 font-semibold text-sm flex items-center gap-2 hover:bg-rose-950/50 transition-colors cursor-pointer whitespace-nowrap"
            >
              <LogOut className="w-4 h-4" />
              <span>Sign Out</span>
            </button>
          </div>
        </form>
      </div>
    </div>
  );
};
