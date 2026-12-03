/**
 * ExitSense Firebase Cloud Functions entrypoints (NOT DEPLOYED).
 *
 * Deployment requires Firebase Blaze plan approval and Firebase Hosting setup
 * for the external Google Play web account-deletion portal.
 */

import { initializeApp } from 'firebase-admin/app';
import { getAuth } from 'firebase-admin/auth';
import { FieldValue, getFirestore } from 'firebase-admin/firestore';
import { onCall, onRequest, HttpsError } from 'firebase-functions/v2/https';
import * as logger from 'firebase-functions/logger';
import {
  executeTrustedAccountDeletion,
  handleWebDeletionRequest
} from './deletionService.js';

initializeApp();

function createAdminFirestoreAdapter(db) {
  return {
    async getUserProfile(uid) {
      const snap = await db.collection('users').doc(uid).get();
      return snap.exists ? snap.data() : null;
    },
    async getUserConversations(uid) {
      const snap = await db.collection('conversations')
        .where('participantUids', 'array-contains', uid)
        .get();
      return snap.docs.map(d => ({ id: d.id, ...d.data() }));
    },
    async getUserReturnRecords(uid) {
      const [repSnap, finSnap] = await Promise.all([
        db.collection('return_records').where('reporterUid', '==', uid).get(),
        db.collection('return_records').where('finderUid', '==', uid).get()
      ]);
      const seen = new Map();
      for (const doc of [...repSnap.docs, ...finSnap.docs]) {
        seen.set(doc.id, { returnId: doc.id, ...doc.data() });
      }
      return Array.from(seen.values());
    },
    async cancelReturnRecord(returnId) {
      await db.collection('return_records').doc(returnId).update({
        status: 'CANCELLED',
        returnedAt: null,
        updatedAt: FieldValue.serverTimestamp()
      });
    },
    async getUserPosts(uid) {
      const snap = await db.collection('lost_found_posts')
        .where('createdByUid', '==', uid)
        .get();
      return snap.docs.map(d => ({ id: d.id, ...d.data() }));
    },
    async anonymizePost(postId, updates) {
      await db.collection('lost_found_posts').doc(postId).update({
        ...updates,
        updatedAt: FieldValue.serverTimestamp()
      });
    },
    async deletePost(postId) {
      await db.collection('lost_found_posts').doc(postId).delete();
    },
    async deleteUserProfile(uid) {
      await db.collection('users').doc(uid).delete().catch(() => {});
    },
    async deletePublicIdReservation(publicId) {
      await db.collection('public_ids').doc(publicId).delete().catch(() => {});
    },
    async upsertDeletionAuditLog(uid, entry) {
      await db.collection('deletion_requests').doc(uid).set({
        ...entry,
        updatedAt: FieldValue.serverTimestamp()
      }, { merge: true });
    }
  };
}

/**
 * Callable Cloud Function for authenticated in-app account deletion.
 */
export const requestAccountDeletion = onCall(async (request) => {
  if (!request.auth?.uid) {
    throw new HttpsError('unauthenticated', 'Authentication is required to delete an account.');
  }

  const db = getFirestore();
  const authAdmin = getAuth();
  const store = createAdminFirestoreAdapter(db);

  return executeTrustedAccountDeletion({
    uid: request.auth.uid,
    authAdmin,
    store,
    logger,
    requestSource: 'in_app'
  });
});

/**
 * HTTPS endpoint supporting the external Google Play web account-deletion portal.
 */
export const webAccountDeletionRequest = onRequest({ cors: false }, async (req, res) => {
  if (req.method !== 'POST') {
    res.status(405).json({ error: 'Method not allowed' });
    return;
  }

  const authHeader = req.get('Authorization') || '';
  const bearerToken = authHeader.startsWith('Bearer ') ? authHeader.slice(7).trim() : '';
  const idToken = bearerToken || req.body?.idToken;

  const db = getFirestore();
  const authAdmin = getAuth();
  const store = createAdminFirestoreAdapter(db);

  const outcome = await handleWebDeletionRequest({
    idToken,
    authAdmin,
    store,
    logger
  });
  res.status(outcome.status).json(outcome.body);
});
