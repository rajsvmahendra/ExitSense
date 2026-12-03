/**
 * Trusted server-side Account Deletion & Privacy Retention Service for ExitSense.
 *
 * Designed for execution with Firebase Admin SDK privileges inside Cloud Functions.
 * Retryable and idempotent: safe to re-run after network timeouts or partial completion,
 * and logs only non-PII operational counts/statuses.
 */

export const DELETED_USER_LABEL = 'Deleted User';

/**
 * Executes server-side account deletion & retention policy enforcement for [uid].
 *
 * @param {object} params
 * @param {string} params.uid Firebase Auth UID of the account to delete
 * @param {object} params.authAdmin Adapter exposing deleteUser(uid)
 * @param {object} params.store Adapter exposing typed Firestore Admin queries & mutations
 * @param {object} [params.logger] Structured non-PII logger (info/warn/error)
 * @param {string} [params.requestSource] "in_app" | "web_portal" | "auth_trigger"
 */
export async function executeTrustedAccountDeletion({
  uid,
  authAdmin,
  store,
  logger = console,
  requestSource = 'in_app'
}) {
  if (!uid || typeof uid !== 'string' || !uid.trim()) {
    throw new Error('uid is required for server-side account deletion.');
  }
  const cleanUid = uid.trim();
  const nowIso = new Date().toISOString();

  await store.upsertDeletionAuditLog(cleanUid, {
    status: 'IN_PROGRESS',
    requestSource,
    updatedAt: nowIso
  });

  // 1. Inspect /users/{uid} and capture publicId before deleting profile/reservation
  const userProfile = await store.getUserProfile(cleanUid);
  const publicId = userProfile?.publicId || null;

  // 2. Inspect conversations & return records involving cleanUid
  const conversations = await store.getUserConversations(cleanUid);
  const returnRecords = await store.getUserReturnRecords(cleanUid);
  const userPosts = await store.getUserPosts(cleanUid);

  // Cancel any PENDING handovers so the surviving peer is never stuck waiting
  let cancelledHandovers = 0;
  for (const record of returnRecords) {
    if (record.status === 'PENDING') {
      await store.cancelReturnRecord(record.returnId, nowIso);
      cancelledHandovers++;
    }
  }

  // Posts referenced by any conversation or return record must not be hard-deleted
  const protectedPostIds = new Set();
  for (const conv of conversations) {
    if (conv.postId) protectedPostIds.add(conv.postId);
  }
  for (const record of returnRecords) {
    if (record.postId && (record.status === 'PENDING' || record.status === 'CONFIRMED')) {
      protectedPostIds.add(record.postId);
    }
  }

  let deletedPosts = 0;
  let anonymizedRetainedPosts = 0;

  for (const post of userPosts) {
    if (post.status === 'RETURNED') {
      // Preserve handover evidence; Admin SDK removes any legacy pre-3F Google display name
      await store.anonymizePost(post.id, {
        posterDisplayName: DELETED_USER_LABEL,
        updatedAt: nowIso
      });
      anonymizedRetainedPosts++;
    } else if (post.status === 'IN_CONTACT' || protectedPostIds.has(post.id)) {
      // Close shared active posts and strip legacy display name without orphaning peer threads
      await store.anonymizePost(post.id, {
        status: 'CLOSED',
        posterDisplayName: DELETED_USER_LABEL,
        updatedAt: nowIso
      });
      anonymizedRetainedPosts++;
    } else {
      await store.deletePost(post.id);
      deletedPosts++;
    }
  }

  // 3. Hard-delete /users/{uid} and /public_ids/{publicId} using Admin SDK privileges
  //    (Client rules forbid deletes on these collections to prevent tampering while active)
  await store.deleteUserProfile(cleanUid);
  if (publicId) {
    await store.deletePublicIdReservation(publicId);
  }

  // 4. Delete Firebase Auth account idempotently
  let authDeleted = false;
  try {
    await authAdmin.deleteUser(cleanUid);
    authDeleted = true;
  } catch (err) {
    if (err?.code === 'auth/user-not-found') {
      authDeleted = true;
    } else {
      throw err;
    }
  }

  const summary = {
    status: 'COMPLETED',
    requestSource,
    deletedPosts,
    anonymizedRetainedPosts,
    cancelledHandovers,
    deletedUserProfile: Boolean(userProfile),
    releasedPublicId: Boolean(publicId),
    authDeleted,
    completedAt: nowIso
  };

  await store.upsertDeletionAuditLog(cleanUid, summary);
  logger.info('Account deletion workflow completed', {
    requestSource,
    deletedPosts,
    anonymizedRetainedPosts,
    cancelledHandovers
  });

  return summary;
}

/**
 * Processes an externally submitted Web Deletion Request (for users who uninstalled the app).
 * Requires a verified ID token / signed challenge token resolved by Firebase Auth Admin.
 */
export async function handleWebDeletionRequest({
  idToken,
  authAdmin,
  store,
  logger = console
}) {
  if (!idToken || typeof idToken !== 'string' || !idToken.trim()) {
    return { status: 400, body: { error: 'Authenticated verification token is required.' } };
  }

  let decoded;
  try {
    decoded = await authAdmin.verifyIdToken(idToken.trim(), true);
  } catch {
    return { status: 401, body: { error: 'Invalid or expired verification token.' } };
  }

  if (!decoded?.uid) {
    return { status: 401, body: { error: 'Could not verify account identity.' } };
  }

  const summary = await executeTrustedAccountDeletion({
    uid: decoded.uid,
    authAdmin,
    store,
    logger,
    requestSource: 'web_portal'
  });

  return {
    status: 200,
    body: {
      deleted: true,
      requestSource: 'web_portal',
      deletedPosts: summary.deletedPosts,
      anonymizedRetainedPosts: summary.anonymizedRetainedPosts,
      cancelledHandovers: summary.cancelledHandovers
    }
  };
}
