import {
  addDoc,
  collection,
  deleteDoc,
  doc,
  getDoc,
  getDocs,
  limit,
  onSnapshot,
  orderBy,
  query,
  serverTimestamp,
  setDoc,
  updateDoc,
} from 'firebase/firestore';
import { User } from 'firebase/auth';
import { isBootstrapAdminEmail } from './adminConfig';
import { auth, db, handleFirestoreError, OperationType } from './firebase';
import {
  AdminOverviewPayload,
  AdminRoleDoc,
  ConversationRecord,
  MessageRecord,
  ModerationBanDoc,
  ModerationLogDoc,
  ModerationReportCategory,
  ModerationReportDoc,
  ModerationReportStatus,
  PublicProfile,
  ReactionRecord,
} from '../types';

export interface CarromReportListItem {
  id: string;
  reporterUid: string;
  targetUid: string;
  matchId: string;
  reason: string;
  createdAt?: unknown;
}

export async function checkUserIsAdmin(user: User | null): Promise<boolean> {
  if (!user || !user.emailVerified) return false;
  if (isBootstrapAdminEmail(user.email)) return true;
  try {
    const snap = await getDoc(doc(db, 'admins', user.uid));
    return snap.exists();
  } catch {
    return false;
  }
}

export function subscribeUserBanStatus(
  uid: string,
  onChange: (ban: ModerationBanDoc | null) => void
): () => void {
  return onSnapshot(
    doc(db, 'moderationBans', uid),
    (snap) => {
      if (!snap.exists()) {
        onChange(null);
        return;
      }
      const data = snap.data() as ModerationBanDoc;
      onChange(data.status === 'banned' ? data : null);
    },
    (err) => handleFirestoreError(err, OperationType.GET, `moderationBans/${uid}`)
  );
}

export async function submitModerationReport(opts: {
  reporterUid: string;
  targetUid: string;
  category: ModerationReportCategory;
  contextId: string;
  contextSummary: string;
  reason: string;
}): Promise<void> {
  const safeTargetUid =
    opts.targetUid && opts.targetUid !== opts.reporterUid
      ? opts.targetUid.slice(0, 128)
      : 'reported_content';
  const cleanReason = opts.reason.trim().slice(0, 300);
  if (cleanReason.length < 2) return;

  try {
    await addDoc(collection(db, 'moderationReports'), {
      reporterUid: opts.reporterUid,
      targetUid: safeTargetUid,
      category: opts.category,
      contextId: opts.contextId.slice(0, 260),
      contextSummary: opts.contextSummary.slice(0, 300),
      reason: cleanReason,
      status: 'open',
      reviewedByUid: '',
      resolutionNote: '',
      createdAt: serverTimestamp(),
      updatedAt: serverTimestamp(),
    });
  } catch (err) {
    handleFirestoreError(err, OperationType.WRITE, 'moderationReports');
  }
}

export async function fetchAdminReports(): Promise<{
  moderationReports: ModerationReportDoc[];
  carromReports: CarromReportListItem[];
}> {
  try {
    const [modSnap, carromSnap] = await Promise.all([
      getDocs(
        query(collection(db, 'moderationReports'), orderBy('createdAt', 'desc'), limit(80))
      ),
      getDocs(
        query(collection(db, 'carromReports'), orderBy('createdAt', 'desc'), limit(80))
      ),
    ]);

    const moderationReports: ModerationReportDoc[] = modSnap.docs.map((d) => ({
      id: d.id,
      ...(d.data() as Omit<ModerationReportDoc, 'id'>),
    }));
    const carromReports: CarromReportListItem[] = carromSnap.docs.map((d) => ({
      id: d.id,
      ...(d.data() as Omit<CarromReportListItem, 'id'>),
    }));

    return { moderationReports, carromReports };
  } catch (err) {
    handleFirestoreError(err, OperationType.LIST, 'moderationReports');
  }
}

export async function updateModerationReportStatus(
  reportId: string,
  status: ModerationReportStatus,
  reviewedByUid: string,
  resolutionNote: string
): Promise<void> {
  try {
    await updateDoc(doc(db, 'moderationReports', reportId), {
      status,
      reviewedByUid,
      resolutionNote: resolutionNote.trim().slice(0, 300),
      updatedAt: serverTimestamp(),
    });
  } catch (err) {
    handleFirestoreError(err, OperationType.UPDATE, `moderationReports/${reportId}`);
  }
}

export async function fetchAllConversations(): Promise<ConversationRecord[]> {
  try {
    const snap = await getDocs(
      query(collection(db, 'conversations'), orderBy('updatedAt', 'desc'), limit(60))
    );
    return snap.docs.map((d) => ({
      id: d.id,
      ...(d.data() as Omit<ConversationRecord, 'id'>),
    }));
  } catch (err) {
    handleFirestoreError(err, OperationType.LIST, 'conversations');
  }
}

export async function fetchConversationMessages(
  conversationId: string
): Promise<MessageRecord[]> {
  try {
    const snap = await getDocs(
      query(
        collection(db, 'conversations', conversationId, 'messages'),
        orderBy('createdAt', 'asc'),
        limit(100)
      )
    );
    return snap.docs.map((d) => ({
      id: d.id,
      ...(d.data() as Omit<MessageRecord, 'id'>),
    }));
  } catch (err) {
    handleFirestoreError(err, OperationType.LIST, `conversations/${conversationId}/messages`);
  }
}

export async function deleteDirectMessage(
  conversationId: string,
  messageId: string
): Promise<void> {
  try {
    await deleteDoc(doc(db, 'conversations', conversationId, 'messages', messageId));
  } catch (err) {
    handleFirestoreError(
      err,
      OperationType.DELETE,
      `conversations/${conversationId}/messages/${messageId}`
    );
  }
}

export async function fetchRecentReactions(): Promise<ReactionRecord[]> {
  try {
    const snap = await getDocs(
      query(collection(db, 'reactions'), orderBy('createdAt', 'desc'), limit(80))
    );
    return snap.docs.map((d) => ({
      id: d.id,
      ...(d.data() as Omit<ReactionRecord, 'id'>),
    }));
  } catch (err) {
    handleFirestoreError(err, OperationType.LIST, 'reactions');
  }
}

export async function deleteReaction(reactionId: string): Promise<void> {
  try {
    await deleteDoc(doc(db, 'reactions', reactionId));
  } catch (err) {
    handleFirestoreError(err, OperationType.DELETE, `reactions/${reactionId}`);
  }
}

export async function fetchAllPublicProfiles(): Promise<PublicProfile[]> {
  try {
    const snap = await getDocs(query(collection(db, 'publicProfiles'), limit(120)));
    return snap.docs.map((d) => d.data() as PublicProfile);
  } catch (err) {
    handleFirestoreError(err, OperationType.LIST, 'publicProfiles');
  }
}

export async function fetchModerationBans(): Promise<ModerationBanDoc[]> {
  try {
    const snap = await getDocs(
      query(collection(db, 'moderationBans'), orderBy('updatedAt', 'desc'), limit(100))
    );
    return snap.docs.map((d) => d.data() as ModerationBanDoc);
  } catch (err) {
    handleFirestoreError(err, OperationType.LIST, 'moderationBans');
  }
}

export async function setModerationBan(opts: {
  targetUid: string;
  displayName: string;
  status: 'banned' | 'active';
  reason: string;
  adminUid: string;
  adminEmail: string;
}): Promise<void> {
  const ref = doc(db, 'moderationBans', opts.targetUid);
  const cleanReason = (opts.reason.trim() || 'Policy violation').slice(0, 300);
  try {
    const existing = await getDoc(ref);
    if (existing.exists()) {
      await updateDoc(ref, {
        status: opts.status,
        reason: cleanReason,
        bannedByUid: opts.adminUid,
        bannedByEmail: opts.adminEmail.slice(0, 254),
        updatedAt: serverTimestamp(),
      });
    } else {
      await setDoc(ref, {
        uid: opts.targetUid,
        displayName: (opts.displayName || 'User').slice(0, 60),
        reason: cleanReason,
        status: opts.status,
        bannedByUid: opts.adminUid,
        bannedByEmail: opts.adminEmail.slice(0, 254),
        createdAt: serverTimestamp(),
        updatedAt: serverTimestamp(),
      });
    }
  } catch (err) {
    handleFirestoreError(err, OperationType.WRITE, `moderationBans/${opts.targetUid}`);
  }
}

export async function fetchAdminsList(): Promise<AdminRoleDoc[]> {
  try {
    const snap = await getDocs(query(collection(db, 'admins'), limit(50)));
    return snap.docs.map((d) => d.data() as AdminRoleDoc);
  } catch (err) {
    handleFirestoreError(err, OperationType.LIST, 'admins');
  }
}

export async function grantAdminRole(opts: {
  targetUid: string;
  email: string;
  displayName: string;
  grantedByUid: string;
}): Promise<void> {
  try {
    await setDoc(doc(db, 'admins', opts.targetUid), {
      uid: opts.targetUid,
      email: opts.email.trim().slice(0, 254),
      displayName: (opts.displayName || 'Moderator').slice(0, 60),
      grantedByUid: opts.grantedByUid,
      createdAt: serverTimestamp(),
    });
  } catch (err) {
    handleFirestoreError(err, OperationType.WRITE, `admins/${opts.targetUid}`);
  }
}

export async function revokeAdminRole(targetUid: string): Promise<void> {
  try {
    await deleteDoc(doc(db, 'admins', targetUid));
  } catch (err) {
    handleFirestoreError(err, OperationType.DELETE, `admins/${targetUid}`);
  }
}

export async function fetchModerationLogs(): Promise<ModerationLogDoc[]> {
  try {
    const snap = await getDocs(
      query(collection(db, 'moderationLogs'), orderBy('createdAt', 'desc'), limit(100))
    );
    return snap.docs.map((d) => ({
      id: d.id,
      ...(d.data() as Omit<ModerationLogDoc, 'id'>),
    }));
  } catch (err) {
    handleFirestoreError(err, OperationType.LIST, 'moderationLogs');
  }
}

export async function appendModerationLog(opts: {
  adminUid: string;
  adminEmail: string;
  action: string;
  targetType: ModerationLogDoc['targetType'];
  targetId: string;
  details: string;
}): Promise<void> {
  try {
    await addDoc(collection(db, 'moderationLogs'), {
      adminUid: opts.adminUid,
      adminEmail: (opts.adminEmail || 'admin').slice(0, 254),
      action: opts.action.slice(0, 64),
      targetType: opts.targetType,
      targetId: opts.targetId.slice(0, 260),
      details: opts.details.slice(0, 400),
      createdAt: serverTimestamp(),
    });
  } catch (err) {
    handleFirestoreError(err, OperationType.WRITE, 'moderationLogs');
  }
}

async function getBearerHeader(): Promise<string> {
  const user = auth.currentUser;
  if (!user) {
    throw new Error('Not signed in');
  }
  const token = await user.getIdToken();
  return `Bearer ${token}`;
}

export async function fetchAdminOverviewApi(): Promise<AdminOverviewPayload> {
  const authHeader = await getBearerHeader();
  const res = await fetch('/api/admin/overview', {
    headers: { Authorization: authHeader },
  });
  const data = (await res.json().catch(() => ({}))) as AdminOverviewPayload & { error?: string };
  if (!res.ok) {
    throw new Error(data.error || `Failed to load admin overview (${res.status})`);
  }
  return data;
}

export async function postAdminActionApi(
  payload: Record<string, unknown>
): Promise<{ ok: boolean; overview: AdminOverviewPayload }> {
  const authHeader = await getBearerHeader();
  const res = await fetch('/api/admin/action', {
    method: 'POST',
    headers: {
      'Content-Type': 'application/json',
      Authorization: authHeader,
    },
    body: JSON.stringify(payload),
  });
  const data = (await res.json().catch(() => ({}))) as {
    ok?: boolean;
    overview?: AdminOverviewPayload;
    error?: string;
  };
  if (!res.ok || !data.overview) {
    throw new Error(data.error || `Action failed (${res.status})`);
  }
  return { ok: Boolean(data.ok), overview: data.overview };
}
