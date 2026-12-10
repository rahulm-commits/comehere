import fs from 'fs';
import path from 'path';
import { fileURLToPath } from 'url';
import { getApp, getApps, initializeApp } from 'firebase-admin/app';
import { getAuth, type DecodedIdToken } from 'firebase-admin/auth';
import { BOOTSTRAP_ADMIN_EMAILS } from '../src/lib/adminConfig.ts';

const __filename = fileURLToPath(import.meta.url);
const __dirname = path.dirname(__filename);

function readProjectId(): string {
  try {
    const raw = fs.readFileSync(
      path.resolve(__dirname, '..', 'firebase-applet-config.json'),
      'utf8'
    );
    const parsed = JSON.parse(raw) as { projectId?: string };
    return parsed.projectId && parsed.projectId !== 'remixed-project-id'
      ? parsed.projectId
      : '';
  } catch {
    return '';
  }
}

const projectId = readProjectId();

function getAdminAuth() {
  if (!projectId) {
    throw new Error('Firebase projectId is not configured');
  }
  const app = getApps().length ? getApp() : initializeApp({ projectId });
  return getAuth(app);
}

function getAllowedAdminEmails(): Set<string> {
  const extra = (process.env.ADMIN_EMAILS || '')
    .split(',')
    .map((s) => s.trim().toLowerCase())
    .filter(Boolean);
  return new Set([...BOOTSTRAP_ADMIN_EMAILS, ...extra]);
}

export async function verifyFirebaseUserToken(
  token: string
): Promise<DecodedIdToken | null> {
  if (!token || token.length < 20) return null;
  try {
    const decoded = await getAdminAuth().verifyIdToken(token);
    return decoded;
  } catch {
    return null;
  }
}

export function isDecodedAdmin(decoded: DecodedIdToken | null): boolean {
  if (!decoded) return false;
  if (decoded.email_verified !== true || !decoded.email) return false;
  return getAllowedAdminEmails().has(decoded.email.toLowerCase());
}

export async function verifyAdminBearerHeader(
  authHeader: string | undefined
): Promise<{ ok: true; decoded: DecodedIdToken } | { ok: false; status: number; error: string }> {
  if (!authHeader || !authHeader.startsWith('Bearer ')) {
    return { ok: false, status: 401, error: 'Missing Authorization Bearer token' };
  }
  const token = authHeader.slice(7).trim();
  const decoded = await verifyFirebaseUserToken(token);
  if (!decoded) {
    return { ok: false, status: 401, error: 'Invalid or expired Firebase ID token' };
  }
  if (!isDecodedAdmin(decoded)) {
    return { ok: false, status: 403, error: 'Moderator privileges required' };
  }
  return { ok: true, decoded };
}
