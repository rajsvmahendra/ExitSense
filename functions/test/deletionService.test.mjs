import test from 'node:test';
import assert from 'node:assert/strict';
import {
  DELETED_USER_LABEL,
  executeTrustedAccountDeletion,
  handleWebDeletionRequest
} from '../deletionService.js';

function createInMemoryAdminHarness() {
  const users = new Map([
    ['u1', { uid: 'u1', publicId: 'EXT-2026-USER1', displayName: 'Real User One', email: 'u1@example.com' }],
    ['u2', { uid: 'u2', publicId: 'EXT-2026-PEER2', displayName: 'Peer Two', email: 'u2@example.com' }]
  ]);
  const publicIds = new Map([
    ['EXT-2026-USER1', { uid: 'u1' }],
    ['EXT-2026-PEER2', { uid: 'u2' }]
  ]);
  const posts = new Map([
    ['p-solo', { id: 'p-solo', createdByUid: 'u1', status: 'ACTIVE', posterDisplayName: 'Real User One' }],
    ['p-shared-active', { id: 'p-shared-active', createdByUid: 'u1', status: 'ACTIVE', posterDisplayName: 'Real User One' }],
    ['p-returned', { id: 'p-returned', createdByUid: 'u1', status: 'RETURNED', posterDisplayName: 'Legacy Real Name' }]
  ]);
  const conversations = new Map([
    ['conv-1', { id: 'conv-1', postId: 'p-shared-active', participantUids: ['u1', 'u2'], status: 'ACTIVE' }]
  ]);
  const returnRecords = new Map([
    ['ret-pending', { returnId: 'ret-pending', postId: 'p-shared-active', reporterUid: 'u1', finderUid: 'u2', status: 'PENDING' }],
    ['ret-confirmed', { returnId: 'ret-confirmed', postId: 'p-returned', reporterUid: 'u1', finderUid: 'u2', status: 'CONFIRMED' }]
  ]);
  const deletedAuthUids = new Set();
  const auditLogs = new Map();

  const authAdmin = {
    async verifyIdToken(token) {
      if (token === 'valid-u1-token') return { uid: 'u1' };
      throw new Error('invalid token');
    },
    async deleteUser(uid) {
      if (deletedAuthUids.has(uid)) {
        const err = new Error('User not found');
        err.code = 'auth/user-not-found';
        throw err;
      }
      deletedAuthUids.add(uid);
    }
  };

  const store = {
    async getUserProfile(uid) { return users.get(uid) || null; },
    async getUserConversations(uid) {
      return Array.from(conversations.values()).filter(c => c.participantUids.includes(uid));
    },
    async getUserReturnRecords(uid) {
      return Array.from(returnRecords.values()).filter(r => r.reporterUid === uid || r.finderUid === uid);
    },
    async cancelReturnRecord(returnId, updatedAt) {
      const existing = returnRecords.get(returnId);
      if (existing) returnRecords.set(returnId, { ...existing, status: 'CANCELLED', updatedAt });
    },
    async getUserPosts(uid) {
      return Array.from(posts.values()).filter(p => p.createdByUid === uid);
    },
    async anonymizePost(postId, updates) {
      const existing = posts.get(postId);
      if (existing) posts.set(postId, { ...existing, ...updates });
    },
    async deletePost(postId) { posts.delete(postId); },
    async deleteUserProfile(uid) { users.delete(uid); },
    async deletePublicIdReservation(publicId) { publicIds.delete(publicId); },
    async upsertDeletionAuditLog(uid, entry) { auditLogs.set(uid, entry); }
  };

  const logs = [];
  const logger = { info: (msg, meta) => logs.push({ msg, meta }) };

  return { users, publicIds, posts, conversations, returnRecords, deletedAuthUids, auditLogs, authAdmin, store, logger, logs };
}

test('executeTrustedAccountDeletion cleans solo posts, closes shared posts, anonymizes legacy RETURNED, cancels PENDING returns, and removes user/public_id', async () => {
  const h = createInMemoryAdminHarness();
  const summary = await executeTrustedAccountDeletion({
    uid: 'u1',
    authAdmin: h.authAdmin,
    store: h.store,
    logger: h.logger
  });

  assert.equal(summary.deletedPosts, 1);
  assert.equal(summary.anonymizedRetainedPosts, 2);
  assert.equal(summary.cancelledHandovers, 1);
  assert.equal(summary.authDeleted, true);

  assert.equal(h.posts.has('p-solo'), false);
  assert.equal(h.posts.get('p-shared-active').status, 'CLOSED');
  assert.equal(h.posts.get('p-shared-active').posterDisplayName, DELETED_USER_LABEL);
  assert.equal(h.posts.get('p-returned').status, 'RETURNED');
  assert.equal(h.posts.get('p-returned').posterDisplayName, DELETED_USER_LABEL);
  assert.equal(h.returnRecords.get('ret-pending').status, 'CANCELLED');
  assert.equal(h.returnRecords.get('ret-confirmed').status, 'CONFIRMED');
  assert.equal(h.users.has('u1'), false);
  assert.equal(h.publicIds.has('EXT-2026-USER1'), false);
  assert.ok(h.conversations.has('conv-1'));

  // Re-running deletion is safe and idempotent (duplicate request safety)
  const retrySummary = await executeTrustedAccountDeletion({
    uid: 'u1',
    authAdmin: h.authAdmin,
    store: h.store,
    logger: h.logger
  });
  assert.equal(retrySummary.authDeleted, true);

  // Operational logs contain counts/status only, never email or PII
  const serializedLogs = JSON.stringify(h.logs);
  assert.equal(serializedLogs.includes('u1@example.com'), false);
  assert.equal(serializedLogs.includes('Real User One'), false);
});

test('handleWebDeletionRequest rejects unauthenticated tokens and executes verified web deletion', async () => {
  const h = createInMemoryAdminHarness();
  const unauthRes = await handleWebDeletionRequest({
    idToken: 'bad-token',
    authAdmin: h.authAdmin,
    store: h.store,
    logger: h.logger
  });
  assert.equal(unauthRes.status, 401);

  const okRes = await handleWebDeletionRequest({
    idToken: 'valid-u1-token',
    authAdmin: h.authAdmin,
    store: h.store,
    logger: h.logger
  });
  assert.equal(okRes.status, 200);
  assert.equal(okRes.body.deleted, true);
  assert.equal(okRes.body.requestSource, 'web_portal');
  assert.equal(h.users.has('u1'), false);
});
