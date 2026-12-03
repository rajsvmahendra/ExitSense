import http from 'http';

function request(options, body) {
  return new Promise((resolve, reject) => {
    const req = http.request(options, (res) => {
      let data = '';
      res.on('data', (chunk) => data += chunk);
      res.on('end', () => resolve({ statusCode: res.statusCode, body: data }));
    });
    req.on('error', reject);
    if (body) req.write(typeof body === 'string' ? body : JSON.stringify(body));
    req.end();
  });
}

function commitBatch(token, writes) {
  return request({
    hostname: '127.0.0.1', port: 8080,
    path: '/v1/projects/demo-exitsense/databases/(default)/documents:commit',
    method: 'POST',
    headers: {
      'Authorization': `Bearer ${token}`,
      'Content-Type': 'application/json'
    }
  }, { writes });
}

function makeToken(uid) {
  const header = Buffer.from(JSON.stringify({ alg: 'none', typ: 'JWT' })).toString('base64url');
  const payload = Buffer.from(JSON.stringify({
    sub: uid,
    user_id: uid,
    aud: 'demo-exitsense',
    iss: 'https://securetoken.google.com/demo-exitsense',
    iat: Math.floor(Date.now() / 1000),
    exp: Math.floor(Date.now() / 1000) + 3600,
    auth_time: Math.floor(Date.now() / 1000)
  })).toString('base64url');
  return `${header}.${payload}.`;
}

function makeDocWrite(docPath, fields, serverTimestamps = [], currentDocument = null, mask = null) {
  const write = {
    update: {
      name: `projects/demo-exitsense/databases/(default)/documents/${docPath}`,
      fields: fields || {}
    }
  };
  if (mask && mask.length > 0) {
    write.updateMask = { fieldPaths: mask };
  }
  if (serverTimestamps.length > 0) {
    write.updateTransforms = serverTimestamps.map(f => ({
      fieldPath: f,
      setToServerValue: 'REQUEST_TIME'
    }));
  }
  if (currentDocument) {
    write.currentDocument = currentDocument;
  }
  return write;
}

function createPostFields(id, type, createdByUid, creatorPublicId, status = 'ACTIVE') {
  return {
    id: { stringValue: id },
    type: { stringValue: type },
    title: { stringValue: 'Item ' + id },
    description: { stringValue: 'Description of ' + id },
    category: { stringValue: 'General' },
    imageUrls: { arrayValue: { values: [] } },
    location: {
      mapValue: {
        fields: {
          latitude: { doubleValue: 37.7749 },
          longitude: { doubleValue: -122.4194 },
          displayName: { stringValue: 'San Francisco' }
        }
      }
    },
    eventTime: { integerValue: '1700000000' },
    createdByUid: { stringValue: createdByUid },
    creatorPublicId: { stringValue: creatorPublicId },
    posterDisplayName: { stringValue: 'User ' + createdByUid },
    status: { stringValue: status },
    matchStatus: { stringValue: 'NONE' }
  };
}

async function getDocumentTx(token, docPath) {
  return request({
    hostname: '127.0.0.1', port: 8080,
    path: `/v1/projects/demo-exitsense/databases/(default)/documents/${docPath}`,
    method: 'GET',
    headers: {
      'Authorization': `Bearer ${token}`
    }
  });
}

// Concurrency-safe mutual confirmation transaction simulator using REST OCC preconditions
async function executeConfirmationTransaction(callerUid, token, returnId, postId, isReporter) {
  const maxRetries = 10;
  for (let attempt = 0; attempt < maxRetries; attempt++) {
    const retRes = await getDocumentTx(token, `return_records/${returnId}`);
    if (retRes.statusCode !== 200) return retRes;
    const retDoc = JSON.parse(retRes.body);
    const retFields = retDoc.fields || {};

    const existingReporterConfirmed = retFields.reporterConfirmed?.booleanValue === true;
    const existingFinderConfirmed = retFields.finderConfirmed?.booleanValue === true;
    const status = retFields.status?.stringValue || 'PENDING';

    if (status === 'CONFIRMED') {
      return { statusCode: 200, status: 'ALREADY_CONFIRMED', body: retRes.body };
    }
    if (status !== 'PENDING') {
      return { statusCode: 400, status: 'TERMINAL_NOT_PENDING', body: retRes.body };
    }

    const postRes = await getDocumentTx(token, `lost_found_posts/${postId}`);
    if (postRes.statusCode !== 200) return postRes;
    const postDoc = JSON.parse(postRes.body);

    // Caller authorization check
    const rUid = retFields.reporterUid?.stringValue;
    const fUid = retFields.finderUid?.stringValue;
    if (callerUid !== rUid && callerUid !== fUid) {
      return { statusCode: 403, status: 'UNAUTHORIZED_CALLER' };
    }

    // Post ID match check
    if (retFields.postId?.stringValue !== postId) {
      return { statusCode: 403, status: 'MISMATCHED_POST_ID' };
    }

    // Concurrency & retry idempotency
    if (isReporter && existingReporterConfirmed && !existingFinderConfirmed) {
      return { statusCode: 200, status: 'AWAITING_FINDER', body: retRes.body };
    }
    if (!isReporter && existingFinderConfirmed && !existingReporterConfirmed) {
      return { statusCode: 200, status: 'AWAITING_REPORTER', body: retRes.body };
    }

    const newReporterConfirmed = isReporter || existingReporterConfirmed;
    const newFinderConfirmed = (!isReporter) || existingFinderConfirmed;
    const bothConfirmed = newReporterConfirmed && newFinderConfirmed;

    const writes = [];
    if (bothConfirmed) {
      writes.push(makeDocWrite(
        `return_records/${returnId}`,
        {
          reporterConfirmed: { booleanValue: true },
          finderConfirmed: { booleanValue: true },
          status: { stringValue: 'CONFIRMED' }
        },
        [
          ...(isReporter && !existingReporterConfirmed ? ['reporterConfirmedAt'] : []),
          ...(!isReporter && !existingFinderConfirmed ? ['finderConfirmedAt'] : []),
          'returnedAt',
          'updatedAt'
        ],
        { updateTime: retDoc.updateTime },
        ['reporterConfirmed', 'finderConfirmed', 'status']
      ));

      writes.push(makeDocWrite(
        `lost_found_posts/${postId}`,
        {
          status: { stringValue: 'RETURNED' },
          returnId: { stringValue: returnId },
          returnedByPublicId: retFields.finderPublicId,
          returnedToPublicId: retFields.reporterPublicId
        },
        ['returnedAt', 'updatedAt'],
        { updateTime: postDoc.updateTime },
        ['status', 'returnId', 'returnedByPublicId', 'returnedToPublicId']
      ));
    } else {
      writes.push(makeDocWrite(
        `return_records/${returnId}`,
        {
          reporterConfirmed: { booleanValue: newReporterConfirmed },
          finderConfirmed: { booleanValue: newFinderConfirmed },
          status: { stringValue: 'PENDING' }
        },
        [
          ...(isReporter && !existingReporterConfirmed ? ['reporterConfirmedAt'] : []),
          ...(!isReporter && !existingFinderConfirmed ? ['finderConfirmedAt'] : []),
          'updatedAt'
        ],
        { updateTime: retDoc.updateTime },
        ['reporterConfirmed', 'finderConfirmed', 'status']
      ));
    }

    const commitRes = await commitBatch(token, writes);
    if (commitRes.statusCode === 400 || commitRes.statusCode === 403 || commitRes.statusCode === 409 || commitRes.statusCode === 412) {
      // OCC Conflict: document updateTime was stale due to concurrent update; sleep with backoff and retry transaction
      await new Promise(r => setTimeout(r, 60 * (attempt + 1)));
      continue;
    }
    return commitRes;
  }
  return { statusCode: 409, body: 'Exceeded max transaction retries' };
}

async function run() {
  console.log('=== STARTING ADVERSARIAL EMULATOR SUITE: PHASE 2 SECURITY CLOSURE ===');
  console.log('=== Timestamp Coverage Matrix, Concurrency, and Message Preview Integrity ===');
  const tokenAlice = makeToken('alice');
  const tokenBob = makeToken('bob');
  const tokenCharlie = makeToken('charlie');
  const tokenDavid = makeToken('david');
  const tokenEve = makeToken('eve');

  let passed = 0;
  let failed = 0;

  function assert(testId, testName, actual, expected) {
    if (actual === expected) {
      console.log(`[PASS] Case ${testId}: ${testName} (Status: ${actual})`);
      passed++;
    } else {
      console.error(`[FAIL] Case ${testId}: ${testName} - Expected ${expected}, got ${actual}`);
      failed++;
    }
  }

  // =========================================================================
  // SECTION 1: UNAUTHENTICATED ACCESS
  // =========================================================================
  const res1 = await request({
    hostname: '127.0.0.1', port: 8080,
    path: '/v1/projects/demo-exitsense/databases/(default)/documents/lost_found_posts',
    method: 'GET'
  });
  assert('1_unauth_read', 'Unauthenticated read of posts blocked', res1.statusCode, 403);

  const res2 = await request({
    hostname: '127.0.0.1', port: 8080,
    path: '/v1/projects/demo-exitsense/databases/(default)/documents/lost_found_posts?documentId=post-unauth',
    method: 'POST',
    headers: { 'Content-Type': 'application/json' }
  }, { fields: createPostFields('post-unauth', 'LOST', 'anonymous', 'EXT-2026-ANON') });
  assert('2_unauth_create', 'Unauthenticated create post blocked', res2.statusCode, 403);

  // =========================================================================
  // SECTION 2: /public_ids TIMESTAMP MATRIX & RESERVATIONS
  // =========================================================================
  // Numeric timestamp on publicId reservation
  const resPidNum = await commitBatch(tokenBob, [
    makeDocWrite('public_ids/EXT-2026-BOB1', { uid: { stringValue: 'bob' }, createdAt: { integerValue: '1700000000' } })
  ]);
  assert('ts_pid_num', 'Public ID reservation with client numeric timestamp blocked', resPidNum.statusCode, 403);

  // Past timestamp on publicId reservation
  const resPidPast = await commitBatch(tokenBob, [
    makeDocWrite('public_ids/EXT-2026-BOB1', { uid: { stringValue: 'bob' }, createdAt: { timestampValue: '2020-01-01T00:00:00Z' } })
  ]);
  assert('ts_pid_past', 'Public ID reservation with arbitrary past timestamp blocked', resPidPast.statusCode, 403);

  // Future timestamp on publicId reservation
  const resPidFuture = await commitBatch(tokenBob, [
    makeDocWrite('public_ids/EXT-2026-BOB1', { uid: { stringValue: 'bob' }, createdAt: { timestampValue: '2099-01-01T00:00:00Z' } })
  ]);
  assert('ts_pid_future', 'Public ID reservation with arbitrary future timestamp blocked', resPidFuture.statusCode, 403);

  // Valid reservation using server timestamp
  const resPidValid = await commitBatch(tokenBob, [
    makeDocWrite('public_ids/EXT-2026-BOB1', { uid: { stringValue: 'bob' } }, ['createdAt'])
  ]);
  assert('ts_pid_valid', 'Bob reserves EXT-2026-BOB1 using server timestamp allowed', resPidValid.statusCode, 200);

  // Alice reserves EXT-2026-ALICE
  const resPidAlice = await commitBatch(tokenAlice, [
    makeDocWrite('public_ids/EXT-2026-ALICE', { uid: { stringValue: 'alice' } }, ['createdAt'])
  ]);
  assert('ts_pid_alice', 'Alice reserves EXT-2026-ALICE allowed', resPidAlice.statusCode, 200);

  // Attempt to update immutable reservation
  const resPidUpdate = await commitBatch(tokenAlice, [
    makeDocWrite('public_ids/EXT-2026-ALICE', { uid: { stringValue: 'alice_new' } })
  ]);
  assert('ts_pid_update_blocked', 'Updating existing public ID reservation blocked', resPidUpdate.statusCode, 403);

  // Attempt to delete reservation
  const resPidDelete = await commitBatch(tokenAlice, [
    { delete: 'projects/demo-exitsense/databases/(default)/documents/public_ids/EXT-2026-ALICE' }
  ]);
  assert('ts_pid_delete_blocked', 'Deleting public ID reservation blocked', resPidDelete.statusCode, 403);

  // =========================================================================
  // SECTION 3: /users TIMESTAMP MATRIX & PROFILE REGISTRATION
  // =========================================================================
  // Profile creation with numeric createdAt
  const resUserNumCreated = await commitBatch(tokenAlice, [
    makeDocWrite('users/alice', {
      userId: { stringValue: 'alice' }, publicId: { stringValue: 'EXT-2026-ALICE' },
      createdAt: { integerValue: '1700000000' }
    }, ['updatedAt'])
  ]);
  assert('ts_user_num_created', 'User profile create with numeric createdAt blocked', resUserNumCreated.statusCode, 403);

  // Profile creation with numeric updatedAt
  const resUserNumUpdated = await commitBatch(tokenAlice, [
    makeDocWrite('users/alice', {
      userId: { stringValue: 'alice' }, publicId: { stringValue: 'EXT-2026-ALICE' },
      updatedAt: { integerValue: '1700000000' }
    }, ['createdAt'])
  ]);
  assert('ts_user_num_updated', 'User profile create with numeric updatedAt blocked', resUserNumUpdated.statusCode, 403);

  // Profile creation with arbitrary past timestamp
  const resUserPast = await commitBatch(tokenAlice, [
    makeDocWrite('users/alice', {
      userId: { stringValue: 'alice' }, publicId: { stringValue: 'EXT-2026-ALICE' },
      createdAt: { timestampValue: '2020-01-01T00:00:00Z' }
    }, ['updatedAt'])
  ]);
  assert('ts_user_past_created', 'User profile create with arbitrary past createdAt blocked', resUserPast.statusCode, 403);

  // Profile creation with arbitrary future timestamp
  const resUserFuture = await commitBatch(tokenAlice, [
    makeDocWrite('users/alice', {
      userId: { stringValue: 'alice' }, publicId: { stringValue: 'EXT-2026-ALICE' },
      updatedAt: { timestampValue: '2099-01-01T00:00:00Z' }
    }, ['createdAt'])
  ]);
  assert('ts_user_future_updated', 'User profile create with arbitrary future updatedAt blocked', resUserFuture.statusCode, 403);

  // Valid Alice profile creation with server timestamps
  const resUserAliceValid = await commitBatch(tokenAlice, [
    makeDocWrite('users/alice', {
      userId: { stringValue: 'alice' }, publicId: { stringValue: 'EXT-2026-ALICE' }, displayName: { stringValue: 'Alice' }
    }, ['createdAt', 'updatedAt'])
  ]);
  assert('ts_user_alice_valid', 'Alice creates /users/alice with server timestamps allowed', resUserAliceValid.statusCode, 200);

  // Profile update: attempting to alter immutable createdAt
  const resUserAlterCreated = await commitBatch(tokenAlice, [
    makeDocWrite('users/alice', {
      createdAt: { timestampValue: '2020-01-01T00:00:00Z' }
    }, ['updatedAt'], null, ['createdAt'])
  ]);
  assert('ts_user_alter_created', 'Profile update altering immutable createdAt blocked', resUserAlterCreated.statusCode, 403);

  // Profile update: numeric updatedAt
  const resUserUpdateNum = await commitBatch(tokenAlice, [
    makeDocWrite('users/alice', {
      displayName: { stringValue: 'Alice Updated' },
      updatedAt: { integerValue: '1700000000' }
    }, [], null, ['displayName', 'updatedAt'])
  ]);
  assert('ts_user_update_num', 'Profile update with numeric updatedAt blocked', resUserUpdateNum.statusCode, 403);

  // Profile update: arbitrary future updatedAt
  const resUserUpdateFuture = await commitBatch(tokenAlice, [
    makeDocWrite('users/alice', {
      displayName: { stringValue: 'Alice Updated' },
      updatedAt: { timestampValue: '2099-01-01T00:00:00Z' }
    }, [], null, ['displayName', 'updatedAt'])
  ]);
  assert('ts_user_update_future', 'Profile update with future updatedAt blocked', resUserUpdateFuture.statusCode, 403);

  // Valid profile update preserving createdAt with server timestamp updatedAt
  const resUserUpdateValid = await commitBatch(tokenAlice, [
    makeDocWrite('users/alice', {
      displayName: { stringValue: 'Alice Verified' }
    }, ['updatedAt'], null, ['displayName'])
  ]);
  assert('ts_user_update_valid', 'Profile update with server timestamp updatedAt allowed', resUserUpdateValid.statusCode, 200);

  // Register Bob profile
  await commitBatch(tokenBob, [
    makeDocWrite('users/bob', {
      userId: { stringValue: 'bob' }, publicId: { stringValue: 'EXT-2026-BOB1' }, displayName: { stringValue: 'Bob' }
    }, ['createdAt', 'updatedAt'])
  ]);

  // Charlie registers
  await commitBatch(tokenCharlie, [
    makeDocWrite('public_ids/EXT-2026-CHARLIE', { uid: { stringValue: 'charlie' } }, ['createdAt'])
  ]);
  await commitBatch(tokenCharlie, [
    makeDocWrite('users/charlie', {
      userId: { stringValue: 'charlie' }, publicId: { stringValue: 'EXT-2026-CHARLIE' }, displayName: { stringValue: 'Charlie' }
    }, ['createdAt', 'updatedAt'])
  ]);

  // =========================================================================
  // SECTION 4: /lost_found_posts TIMESTAMP MATRIX & LIFECYCLE
  // =========================================================================
  // Post create with numeric createdAt
  const resPostNumCreated = await commitBatch(tokenAlice, [
    makeDocWrite('lost_found_posts/post-num', {
      ...createPostFields('post-num', 'LOST', 'alice', 'EXT-2026-ALICE'),
      createdAt: { integerValue: '1700000000' }
    }, ['updatedAt'])
  ]);
  assert('ts_post_create_num_created', 'Post create with numeric createdAt blocked', resPostNumCreated.statusCode, 403);

  // Post create with numeric updatedAt
  const resPostNumUpdated = await commitBatch(tokenAlice, [
    makeDocWrite('lost_found_posts/post-num2', {
      ...createPostFields('post-num2', 'LOST', 'alice', 'EXT-2026-ALICE'),
      updatedAt: { integerValue: '1700000000' }
    }, ['createdAt'])
  ]);
  assert('ts_post_create_num_updated', 'Post create with numeric updatedAt blocked', resPostNumUpdated.statusCode, 403);

  // Post create with arbitrary past createdAt
  const resPostPast = await commitBatch(tokenAlice, [
    makeDocWrite('lost_found_posts/post-past', {
      ...createPostFields('post-past', 'LOST', 'alice', 'EXT-2026-ALICE'),
      createdAt: { timestampValue: '2020-01-01T00:00:00Z' }
    }, ['updatedAt'])
  ]);
  assert('ts_post_create_past', 'Post create with arbitrary past createdAt blocked', resPostPast.statusCode, 403);

  // Post create with arbitrary future updatedAt
  const resPostFuture = await commitBatch(tokenAlice, [
    makeDocWrite('lost_found_posts/post-fut', {
      ...createPostFields('post-fut', 'LOST', 'alice', 'EXT-2026-ALICE'),
      updatedAt: { timestampValue: '2099-01-01T00:00:00Z' }
    }, ['createdAt'])
  ]);
  assert('ts_post_create_future', 'Post create with arbitrary future updatedAt blocked', resPostFuture.statusCode, 403);

  // Post create injecting non-null returnedAt
  const resPostInjectReturnedAt = await commitBatch(tokenAlice, [
    makeDocWrite('lost_found_posts/post-ret-init', {
      ...createPostFields('post-ret-init', 'LOST', 'alice', 'EXT-2026-ALICE'),
      returnedAt: { timestampValue: '2026-11-01T00:00:00Z' }
    }, ['createdAt', 'updatedAt'])
  ]);
  assert('ts_post_create_inject_returned_at', 'Post create injecting returnedAt blocked', resPostInjectReturnedAt.statusCode, 403);

  // Valid Alice creates post-1
  const resPostValid = await commitBatch(tokenAlice, [
    makeDocWrite('lost_found_posts/post-1', createPostFields('post-1', 'LOST', 'alice', 'EXT-2026-ALICE'), ['createdAt', 'updatedAt'])
  ]);
  assert('ts_post_create_valid', 'Alice creates valid post-1 with server timestamps allowed', resPostValid.statusCode, 200);

  // Post update (Branch 1): altering immutable createdAt
  const resPostAlterCreated = await commitBatch(tokenAlice, [
    makeDocWrite('lost_found_posts/post-1', {
      createdAt: { timestampValue: '2020-01-01T00:00:00Z' }
    }, ['updatedAt'], null, ['createdAt'])
  ]);
  assert('ts_post_b1_alter_created', 'Post update altering immutable createdAt blocked', resPostAlterCreated.statusCode, 403);

  // Post update (Branch 1): numeric updatedAt
  const resPostUpdateNum = await commitBatch(tokenAlice, [
    makeDocWrite('lost_found_posts/post-1', {
      title: { stringValue: 'Updated title' },
      updatedAt: { integerValue: '1700000000' }
    }, [], null, ['title', 'updatedAt'])
  ]);
  assert('ts_post_b1_num_updated', 'Post update with numeric updatedAt blocked', resPostUpdateNum.statusCode, 403);

  // Post update (Branch 1): arbitrary past updatedAt
  const resPostUpdatePast = await commitBatch(tokenAlice, [
    makeDocWrite('lost_found_posts/post-1', {
      title: { stringValue: 'Updated title' },
      updatedAt: { timestampValue: '2020-01-01T00:00:00Z' }
    }, [], null, ['title', 'updatedAt'])
  ]);
  assert('ts_post_b1_past_updated', 'Post update with arbitrary past updatedAt blocked', resPostUpdatePast.statusCode, 403);

  // Post update (Branch 1): injecting returnedAt via Branch 1
  const resPostB1InjectReturnedAt = await commitBatch(tokenAlice, [
    makeDocWrite('lost_found_posts/post-1', {
      returnedAt: { timestampValue: '2026-11-01T00:00:00Z' }
    }, ['updatedAt'], null, ['returnedAt'])
  ]);
  assert('ts_post_b1_inject_returned_at', 'Post update injecting returnedAt in Branch 1 blocked', resPostB1InjectReturnedAt.statusCode, 403);

  // Valid post update (Branch 1) with server timestamp
  const resPostB1Valid = await commitBatch(tokenAlice, [
    makeDocWrite('lost_found_posts/post-1', {
      title: { stringValue: 'Black Leather Wallet (Lost near lobby)' }
    }, ['updatedAt'], null, ['title'])
  ]);
  assert('ts_post_b1_valid', 'Post update with server timestamp allowed', resPostB1Valid.statusCode, 200);

  // =========================================================================
  // SECTION 5: /conversations TIMESTAMP MATRIX & PREVIEW INTEGRITY
  // =========================================================================
  // Conversation create with numeric createdAt
  const resConvNumCreated = await commitBatch(tokenBob, [
    makeDocWrite('conversations/conv-num', {
      postId: { stringValue: 'post-1' },
      participantUids: { arrayValue: { values: [{ stringValue: 'alice' }, { stringValue: 'bob' }] } },
      participantPublicIds: { arrayValue: { values: [{ stringValue: 'EXT-2026-ALICE' }, { stringValue: 'EXT-2026-BOB1' }] } },
      status: { stringValue: 'ACTIVE' },
      createdAt: { integerValue: '1700000000' }
    }, ['updatedAt'])
  ]);
  assert('ts_conv_create_num_created', 'Conversation create with numeric createdAt blocked', resConvNumCreated.statusCode, 403);

  // Conversation create with arbitrary past timestamp
  const resConvPast = await commitBatch(tokenBob, [
    makeDocWrite('conversations/conv-past', {
      postId: { stringValue: 'post-1' },
      participantUids: { arrayValue: { values: [{ stringValue: 'alice' }, { stringValue: 'bob' }] } },
      participantPublicIds: { arrayValue: { values: [{ stringValue: 'EXT-2026-ALICE' }, { stringValue: 'EXT-2026-BOB1' }] } },
      status: { stringValue: 'ACTIVE' },
      createdAt: { timestampValue: '2020-01-01T00:00:00Z' }
    }, ['updatedAt'])
  ]);
  assert('ts_conv_create_past', 'Conversation create with arbitrary past createdAt blocked', resConvPast.statusCode, 403);

  // Conversation create injecting initial lastMessageTimestamp
  const resConvInjectPreviewTime = await commitBatch(tokenBob, [
    makeDocWrite('conversations/conv-init-prev', {
      postId: { stringValue: 'post-1' },
      participantUids: { arrayValue: { values: [{ stringValue: 'alice' }, { stringValue: 'bob' }] } },
      participantPublicIds: { arrayValue: { values: [{ stringValue: 'EXT-2026-ALICE' }, { stringValue: 'EXT-2026-BOB1' }] } },
      status: { stringValue: 'ACTIVE' },
      lastMessageTimestamp: { timestampValue: '2026-11-01T00:00:00Z' }
    }, ['createdAt', 'updatedAt'])
  ]);
  assert('ts_conv_create_inject_preview_time', 'Conversation create injecting lastMessageTimestamp blocked', resConvInjectPreviewTime.statusCode, 403);

  // Valid Bob creates conv-1 with Alice
  const resConvValid = await commitBatch(tokenBob, [
    makeDocWrite('conversations/conv-1', {
      postId: { stringValue: 'post-1' },
      participantUids: { arrayValue: { values: [{ stringValue: 'alice' }, { stringValue: 'bob' }] } },
      participantPublicIds: { arrayValue: { values: [{ stringValue: 'EXT-2026-ALICE' }, { stringValue: 'EXT-2026-BOB1' }] } },
      status: { stringValue: 'ACTIVE' }
    }, ['createdAt', 'updatedAt'])
  ]);
  assert('ts_conv_create_valid', 'Bob creates valid conv-1 with server timestamps allowed', resConvValid.statusCode, 200);

  // Conversation update (Branch 1): altering immutable createdAt
  const resConvAlterCreated = await commitBatch(tokenBob, [
    makeDocWrite('conversations/conv-1', {
      createdAt: { timestampValue: '2020-01-01T00:00:00Z' }
    }, ['updatedAt'], null, ['createdAt'])
  ]);
  assert('ts_conv_b1_alter_created', 'Conversation update altering immutable createdAt blocked', resConvAlterCreated.statusCode, 403);

  // =========================================================================
  // SECTION 6: /conversations/{id}/messages TIMESTAMP MATRIX & ATOMIC PREVIEWS
  // =========================================================================
  // Message create with numeric createdAt
  const resMsgNumCreated = await commitBatch(tokenBob, [
    makeDocWrite('conversations/conv-1/messages/msg-num', {
      conversationId: { stringValue: 'conv-1' }, senderUid: { stringValue: 'bob' },
      senderPublicId: { stringValue: 'EXT-2026-BOB1' }, text: { stringValue: 'Numeric msg' },
      createdAt: { integerValue: '1700000000' }
    }),
    makeDocWrite('conversations/conv-1', {
      lastMessageId: { stringValue: 'msg-num' }, lastMessage: { stringValue: 'Numeric msg' },
      lastMessageSenderUid: { stringValue: 'bob' }
    }, ['lastMessageTimestamp', 'updatedAt'], null, ['lastMessageId', 'lastMessage', 'lastMessageSenderUid'])
  ]);
  assert('ts_msg_num_created', 'Message create with numeric createdAt blocked', resMsgNumCreated.statusCode, 403);

  // Message create with arbitrary future timestamp
  const resMsgFutureCreated = await commitBatch(tokenBob, [
    makeDocWrite('conversations/conv-1/messages/msg-fut', {
      conversationId: { stringValue: 'conv-1' }, senderUid: { stringValue: 'bob' },
      senderPublicId: { stringValue: 'EXT-2026-BOB1' }, text: { stringValue: 'Future msg' },
      createdAt: { timestampValue: '2099-01-01T00:00:00Z' }
    }),
    makeDocWrite('conversations/conv-1', {
      lastMessageId: { stringValue: 'msg-fut' }, lastMessage: { stringValue: 'Future msg' },
      lastMessageSenderUid: { stringValue: 'bob' }
    }, ['lastMessageTimestamp', 'updatedAt'], null, ['lastMessageId', 'lastMessage', 'lastMessageSenderUid'])
  ]);
  assert('ts_msg_future_created', 'Message create with arbitrary future createdAt blocked', resMsgFutureCreated.statusCode, 403);

  // Preview update with numeric lastMessageTimestamp
  const resPreviewNum = await commitBatch(tokenBob, [
    makeDocWrite('conversations/conv-1/messages/msg-prev-num', {
      conversationId: { stringValue: 'conv-1' }, senderUid: { stringValue: 'bob' },
      senderPublicId: { stringValue: 'EXT-2026-BOB1' }, text: { stringValue: 'Prev num' }
    }, ['createdAt']),
    makeDocWrite('conversations/conv-1', {
      lastMessageId: { stringValue: 'msg-prev-num' }, lastMessage: { stringValue: 'Prev num' },
      lastMessageSenderUid: { stringValue: 'bob' }, lastMessageTimestamp: { integerValue: '1700000000' }
    }, ['updatedAt'], null, ['lastMessageId', 'lastMessage', 'lastMessageSenderUid', 'lastMessageTimestamp'])
  ]);
  assert('ts_preview_num', 'Preview update with numeric lastMessageTimestamp blocked', resPreviewNum.statusCode, 403);

  // Section 4 Consistency Requirement: Solo message without preview update
  const resMsgSolo = await commitBatch(tokenBob, [
    makeDocWrite('conversations/conv-1/messages/msg-solo', {
      conversationId: { stringValue: 'conv-1' }, senderUid: { stringValue: 'bob' },
      senderPublicId: { stringValue: 'EXT-2026-BOB1' }, text: { stringValue: 'Solo msg' }
    }, ['createdAt'])
  ]);
  assert('msg_solo_without_preview', 'Message create without atomic preview update in batch blocked', resMsgSolo.statusCode, 403);

  // Section 4 Consistency Requirement: Preview update without matching message
  const resPreviewGhost = await commitBatch(tokenBob, [
    makeDocWrite('conversations/conv-1', {
      lastMessageId: { stringValue: 'msg-ghost' }, lastMessage: { stringValue: 'Ghost preview' },
      lastMessageSenderUid: { stringValue: 'bob' }
    }, ['lastMessageTimestamp', 'updatedAt'], null, ['lastMessageId', 'lastMessage', 'lastMessageSenderUid'])
  ]);
  assert('preview_without_message', 'Preview update without matching message in batch blocked', resPreviewGhost.statusCode, 403);

  // Section 4 Consistency Requirement: Preview text mismatch
  const resPreviewMismatchText = await commitBatch(tokenBob, [
    makeDocWrite('conversations/conv-1/messages/msg-mismatch', {
      conversationId: { stringValue: 'conv-1' }, senderUid: { stringValue: 'bob' },
      senderPublicId: { stringValue: 'EXT-2026-BOB1' }, text: { stringValue: 'Original text' }
    }, ['createdAt']),
    makeDocWrite('conversations/conv-1', {
      lastMessageId: { stringValue: 'msg-mismatch' }, lastMessage: { stringValue: 'Tampered preview' },
      lastMessageSenderUid: { stringValue: 'bob' }
    }, ['lastMessageTimestamp', 'updatedAt'], null, ['lastMessageId', 'lastMessage', 'lastMessageSenderUid'])
  ]);
  assert('preview_mismatch_text', 'Preview update with tampered preview text blocked', resPreviewMismatchText.statusCode, 403);

  // Section 4 Consistency Requirement: Preview senderUid mismatch
  const resPreviewMismatchSender = await commitBatch(tokenBob, [
    makeDocWrite('conversations/conv-1/messages/msg-mismatch-sender', {
      conversationId: { stringValue: 'conv-1' }, senderUid: { stringValue: 'bob' },
      senderPublicId: { stringValue: 'EXT-2026-BOB1' }, text: { stringValue: 'Hello' }
    }, ['createdAt']),
    makeDocWrite('conversations/conv-1', {
      lastMessageId: { stringValue: 'msg-mismatch-sender' }, lastMessage: { stringValue: 'Hello' },
      lastMessageSenderUid: { stringValue: 'alice' }
    }, ['lastMessageTimestamp', 'updatedAt'], null, ['lastMessageId', 'lastMessage', 'lastMessageSenderUid'])
  ]);
  assert('preview_mismatch_sender', 'Preview update with mismatched lastMessageSenderUid blocked', resPreviewMismatchSender.statusCode, 403);

  // Section 4 Consistency Requirement: Unauthorized non-participant sending message
  const resMsgUnauth = await commitBatch(tokenCharlie, [
    makeDocWrite('conversations/conv-1/messages/msg-unauth', {
      conversationId: { stringValue: 'conv-1' }, senderUid: { stringValue: 'charlie' },
      senderPublicId: { stringValue: 'EXT-2026-CHARLIE' }, text: { stringValue: 'Intruder' }
    }, ['createdAt']),
    makeDocWrite('conversations/conv-1', {
      lastMessageId: { stringValue: 'msg-unauth' }, lastMessage: { stringValue: 'Intruder' },
      lastMessageSenderUid: { stringValue: 'charlie' }
    }, ['lastMessageTimestamp', 'updatedAt'], null, ['lastMessageId', 'lastMessage', 'lastMessageSenderUid'])
  ]);
  assert('msg_unauthorized_sender', 'Non-participant Charlie sending message in conv-1 blocked', resMsgUnauth.statusCode, 403);

  // Valid Atomic Batch: Bob sends message 1 with matching preview
  const resMsg1Valid = await commitBatch(tokenBob, [
    makeDocWrite('conversations/conv-1/messages/msg-1', {
      conversationId: { stringValue: 'conv-1' }, senderUid: { stringValue: 'bob' },
      senderPublicId: { stringValue: 'EXT-2026-BOB1' }, text: { stringValue: 'Hello Alice, I have your wallet.' }
    }, ['createdAt']),
    makeDocWrite('conversations/conv-1', {
      lastMessageId: { stringValue: 'msg-1' }, lastMessage: { stringValue: 'Hello Alice, I have your wallet.' },
      lastMessageSenderUid: { stringValue: 'bob' }
    }, ['lastMessageTimestamp', 'updatedAt'], null, ['lastMessageId', 'lastMessage', 'lastMessageSenderUid'])
  ]);
  assert('msg_atomic_valid', 'Bob sends message and updates preview in atomic batch allowed', resMsg1Valid.statusCode, 200);

  // Message immutability: attempting to edit sent message
  const resMsgEdit = await commitBatch(tokenBob, [
    makeDocWrite('conversations/conv-1/messages/msg-1', { text: { stringValue: 'Edited text' } }, ['updatedAt'])
  ]);
  assert('msg_immutable_edit', 'Editing existing sent message blocked', resMsgEdit.statusCode, 403);

  // Message immutability: attempting to delete message
  const resMsgDelete = await commitBatch(tokenBob, [
    { delete: 'projects/demo-exitsense/databases/(default)/documents/conversations/conv-1/messages/msg-1' }
  ]);
  assert('msg_immutable_delete', 'Deleting sent message blocked', resMsgDelete.statusCode, 403);

  // =========================================================================
  // SECTION 7: /return_records TIMESTAMP MATRIX & LIFECYCLE
  // =========================================================================
  // Return record create with numeric createdAt
  const resRetNumCreated = await commitBatch(tokenAlice, [
    makeDocWrite('return_records/ret-num', {
      postId: { stringValue: 'post-1' }, reporterUid: { stringValue: 'alice' }, finderUid: { stringValue: 'bob' },
      reporterPublicId: { stringValue: 'EXT-2026-ALICE' }, finderPublicId: { stringValue: 'EXT-2026-BOB1' },
      status: { stringValue: 'PENDING' }, createdAt: { integerValue: '1700000000' }
    }, ['updatedAt'])
  ]);
  assert('ts_ret_create_num_created', 'Return record create with numeric createdAt blocked', resRetNumCreated.statusCode, 403);

  // Return record create with arbitrary past createdAt
  const resRetPastCreated = await commitBatch(tokenAlice, [
    makeDocWrite('return_records/ret-past', {
      postId: { stringValue: 'post-1' }, reporterUid: { stringValue: 'alice' }, finderUid: { stringValue: 'bob' },
      reporterPublicId: { stringValue: 'EXT-2026-ALICE' }, finderPublicId: { stringValue: 'EXT-2026-BOB1' },
      status: { stringValue: 'PENDING' }, createdAt: { timestampValue: '2020-01-01T00:00:00Z' }
    }, ['updatedAt'])
  ]);
  assert('ts_ret_create_past_created', 'Return record create with arbitrary past createdAt blocked', resRetPastCreated.statusCode, 403);

  // Return record create injecting confirmation timestamp
  const resRetInjectConfirm = await commitBatch(tokenAlice, [
    makeDocWrite('return_records/ret-inject-cf', {
      postId: { stringValue: 'post-1' }, reporterUid: { stringValue: 'alice' }, finderUid: { stringValue: 'bob' },
      reporterPublicId: { stringValue: 'EXT-2026-ALICE' }, finderPublicId: { stringValue: 'EXT-2026-BOB1' },
      status: { stringValue: 'PENDING' }, reporterConfirmedAt: { timestampValue: '2026-11-01T00:00:00Z' }
    }, ['createdAt', 'updatedAt'])
  ]);
  assert('ts_ret_create_inject_confirm', 'Return record create injecting confirmation timestamp blocked', resRetInjectConfirm.statusCode, 403);

  // Return record create injecting returnedAt
  const resRetInjectReturnedAt = await commitBatch(tokenAlice, [
    makeDocWrite('return_records/ret-inject-ret', {
      postId: { stringValue: 'post-1' }, reporterUid: { stringValue: 'alice' }, finderUid: { stringValue: 'bob' },
      reporterPublicId: { stringValue: 'EXT-2026-ALICE' }, finderPublicId: { stringValue: 'EXT-2026-BOB1' },
      status: { stringValue: 'PENDING' }, returnedAt: { timestampValue: '2026-11-01T00:00:00Z' }
    }, ['createdAt', 'updatedAt'])
  ]);
  assert('ts_ret_create_inject_returned_at', 'Return record create injecting returnedAt blocked', resRetInjectReturnedAt.statusCode, 403);

  // Valid Alice creates return record ret-1
  const resRet1Valid = await commitBatch(tokenAlice, [
    makeDocWrite('return_records/ret-1', {
      postId: { stringValue: 'post-1' }, reporterUid: { stringValue: 'alice' }, finderUid: { stringValue: 'bob' },
      reporterPublicId: { stringValue: 'EXT-2026-ALICE' }, finderPublicId: { stringValue: 'EXT-2026-BOB1' },
      status: { stringValue: 'PENDING' }, reporterConfirmed: { booleanValue: false }, finderConfirmed: { booleanValue: false }
    }, ['createdAt', 'updatedAt'])
  ]);
  assert('ts_ret_create_valid', 'Alice creates valid ret-1 with server timestamps allowed', resRet1Valid.statusCode, 200);

  // Update return record: altering immutable createdAt
  const resRetAlterCreated = await commitBatch(tokenAlice, [
    makeDocWrite('return_records/ret-1', {
      createdAt: { timestampValue: '2020-01-01T00:00:00Z' }
    }, ['updatedAt'], null, ['createdAt'])
  ]);
  assert('ts_ret_alter_created', 'Return record update altering immutable createdAt blocked', resRetAlterCreated.statusCode, 403);

  // Participant updates: Finder attempting to forge reporter's confirmation
  const resRetForgeReporter = await commitBatch(tokenBob, [
    makeDocWrite('return_records/ret-1', {
      reporterConfirmed: { booleanValue: true }
    }, ['reporterConfirmedAt', 'updatedAt'], null, ['reporterConfirmed'])
  ]);
  assert('ret_forge_reporter', 'Finder attempting to forge reporterConfirmed blocked', resRetForgeReporter.statusCode, 403);

  // Participant updates: Client-supplied numeric confirmation timestamp
  const resRetNumConfirm = await commitBatch(tokenBob, [
    makeDocWrite('return_records/ret-1', {
      finderConfirmed: { booleanValue: true }, finderConfirmedAt: { integerValue: '1700000000' }
    }, ['updatedAt'], null, ['finderConfirmed', 'finderConfirmedAt'])
  ]);
  assert('ts_ret_num_confirm', 'Client-supplied numeric confirmation timestamp blocked', resRetNumConfirm.statusCode, 403);

  // Participant updates: Client-supplied future confirmation timestamp
  const resRetFutureConfirm = await commitBatch(tokenBob, [
    makeDocWrite('return_records/ret-1', {
      finderConfirmed: { booleanValue: true }, finderConfirmedAt: { timestampValue: '2099-01-01T00:00:00Z' }
    }, ['updatedAt'], null, ['finderConfirmed', 'finderConfirmedAt'])
  ]);
  assert('ts_ret_future_confirm', 'Client-supplied future confirmation timestamp blocked', resRetFutureConfirm.statusCode, 403);

  // Participant updates: Attempting to set returnedAt while still PENDING (only one confirmed)
  const resRetPendingReturnedAt = await commitBatch(tokenBob, [
    makeDocWrite('return_records/ret-1', {
      finderConfirmed: { booleanValue: true }, status: { stringValue: 'PENDING' }
    }, ['finderConfirmedAt', 'returnedAt', 'updatedAt'], null, ['finderConfirmed', 'status'])
  ]);
  assert('ts_ret_pending_inject_returned_at', 'Setting returnedAt while status is PENDING blocked', resRetPendingReturnedAt.statusCode, 403);

  // Valid first confirmation: Bob confirms first with server timestamp
  const resBobConfirm1 = await commitBatch(tokenBob, [
    makeDocWrite('return_records/ret-1', {
      finderConfirmed: { booleanValue: true }
    }, ['finderConfirmedAt', 'updatedAt'], null, ['finderConfirmed'])
  ]);
  assert('ret_finder_confirms_first', 'Finder confirms first with server timestamp (remains PENDING) allowed', resBobConfirm1.statusCode, 200);

  // Read recorded finderConfirmedAt
  const getRet1Res = await getDocumentTx(tokenBob, 'return_records/ret-1');
  const ret1Doc = JSON.parse(getRet1Res.body);
  const recordedFinderTime = ret1Doc.fields?.finderConfirmedAt;

  // Duplicate retry preserving recorded timestamp succeeds idempotently
  const resBobRetry = await commitBatch(tokenBob, [
    makeDocWrite('return_records/ret-1', {
      finderConfirmed: { booleanValue: true }, finderConfirmedAt: recordedFinderTime
    }, ['updatedAt'], null, ['finderConfirmed', 'finderConfirmedAt'])
  ]);
  assert('ret_duplicate_retry_allowed', 'Duplicate retry preserving recorded timestamp allowed', resBobRetry.statusCode, 200);

  // Duplicate retry attempting to alter recorded confirmation timestamp
  const resBobAlterTime = await commitBatch(tokenBob, [
    makeDocWrite('return_records/ret-1', {
      finderConfirmed: { booleanValue: true }, finderConfirmedAt: { timestampValue: '2020-01-01T00:00:00Z' }
    }, ['updatedAt'], null, ['finderConfirmed', 'finderConfirmedAt'])
  ]);
  assert('ret_alter_confirmed_time_blocked', 'Retry attempting to alter recorded confirmation timestamp blocked', resBobAlterTime.statusCode, 403);

  // Second confirmation: solo return record update without linked post update
  const resSoloReturnFinal = await commitBatch(tokenAlice, [
    makeDocWrite('return_records/ret-1', {
      reporterConfirmed: { booleanValue: true }, finderConfirmed: { booleanValue: true },
      status: { stringValue: 'CONFIRMED' }
    }, ['reporterConfirmedAt', 'returnedAt', 'updatedAt'], null, ['reporterConfirmed', 'finderConfirmed', 'status'])
  ]);
  assert('ret_solo_return_final_blocked', 'Solo return record update to CONFIRMED without post update blocked', resSoloReturnFinal.statusCode, 403);

  // Second confirmation: solo post update without return record update
  const resSoloPostFinal = await commitBatch(tokenAlice, [
    makeDocWrite('lost_found_posts/post-1', {
      status: { stringValue: 'RETURNED' }, returnId: { stringValue: 'ret-1' },
      returnedByPublicId: { stringValue: 'EXT-2026-BOB1' }, returnedToPublicId: { stringValue: 'EXT-2026-ALICE' }
    }, ['returnedAt', 'updatedAt'], null, ['status', 'returnId', 'returnedByPublicId', 'returnedToPublicId'])
  ]);
  assert('ret_solo_post_final_blocked', 'Solo post update to RETURNED without return record update blocked', resSoloPostFinal.statusCode, 403);

  // Valid Atomic Batch: Alice confirms second (Both confirmed, post RETURNED, return CONFIRMED)
  const resAtomicFinalValid = await commitBatch(tokenAlice, [
    makeDocWrite('return_records/ret-1', {
      reporterConfirmed: { booleanValue: true }, finderConfirmed: { booleanValue: true },
      status: { stringValue: 'CONFIRMED' }
    }, ['reporterConfirmedAt', 'returnedAt', 'updatedAt'], null, ['reporterConfirmed', 'finderConfirmed', 'status']),
    makeDocWrite('lost_found_posts/post-1', {
      status: { stringValue: 'RETURNED' }, returnId: { stringValue: 'ret-1' },
      returnedByPublicId: { stringValue: 'EXT-2026-BOB1' }, returnedToPublicId: { stringValue: 'EXT-2026-ALICE' }
    }, ['returnedAt', 'updatedAt'], null, ['status', 'returnId', 'returnedByPublicId', 'returnedToPublicId'])
  ]);
  assert('ret_atomic_handover_success', 'Atomic batch: ret-1 CONFIRMED and post-1 RETURNED with server timestamps allowed', resAtomicFinalValid.statusCode, 200);

  // Terminal state protection: attempting to alter return record after CONFIRMED
  const resRetTerminalRetry = await commitBatch(tokenAlice, [
    makeDocWrite('return_records/ret-1', {
      status: { stringValue: 'CONFIRMED' }
    }, ['updatedAt'], null, ['status'])
  ]);
  assert('ret_terminal_confirmed_immutable', 'Altering return record after terminal CONFIRMED blocked', resRetTerminalRetry.statusCode, 403);

  // Terminal state protection: attempting to alter post after RETURNED
  const resPostTerminalAlter = await commitBatch(tokenAlice, [
    makeDocWrite('lost_found_posts/post-1', {
      title: { stringValue: 'Altered after returned' }
    }, ['updatedAt'], null, ['title'])
  ]);
  assert('post_terminal_returned_immutable', 'Altering post after terminal RETURNED blocked', resPostTerminalAlter.statusCode, 403);

  // =========================================================================
  // SECTION 8: CANCELLATION WORKFLOW & IMMUTABILITY
  // =========================================================================
  // 1. Create post-cancel first
  await commitBatch(tokenAlice, [
    makeDocWrite('lost_found_posts/post-cancel', createPostFields('post-cancel', 'LOST', 'alice', 'EXT-2026-ALICE'), ['createdAt', 'updatedAt'])
  ]);

  // 2. Then create ret-cancel referencing existing post-cancel
  await commitBatch(tokenAlice, [
    makeDocWrite('return_records/ret-cancel', {
      postId: { stringValue: 'post-cancel' }, reporterUid: { stringValue: 'alice' }, finderUid: { stringValue: 'bob' },
      reporterPublicId: { stringValue: 'EXT-2026-ALICE' }, finderPublicId: { stringValue: 'EXT-2026-BOB1' },
      status: { stringValue: 'PENDING' }, reporterConfirmed: { booleanValue: false }, finderConfirmed: { booleanValue: false }
    }, ['createdAt', 'updatedAt'])
  ]);

  // Attempting to cancel with injected returnedAt
  const resCancelInjectReturnedAt = await commitBatch(tokenAlice, [
    makeDocWrite('return_records/ret-cancel', {
      status: { stringValue: 'CANCELLED' }
    }, ['returnedAt', 'updatedAt'], null, ['status'])
  ]);
  assert('cancel_inject_returned_at_blocked', 'Cancelling return record with injected returnedAt blocked', resCancelInjectReturnedAt.statusCode, 403);

  // Valid cancellation by reporter
  const resCancelValid = await commitBatch(tokenAlice, [
    makeDocWrite('return_records/ret-cancel', {
      status: { stringValue: 'CANCELLED' }
    }, ['updatedAt'], null, ['status'])
  ]);
  assert('cancel_valid_by_participant', 'Participant cancels pending return record allowed', resCancelValid.statusCode, 200);

  // Attempting to confirm after CANCELLED
  const resConfirmAfterCancel = await commitBatch(tokenBob, [
    makeDocWrite('return_records/ret-cancel', {
      finderConfirmed: { booleanValue: true }, status: { stringValue: 'CONFIRMED' }
    }, ['finderConfirmedAt', 'returnedAt', 'updatedAt'], null, ['finderConfirmed', 'status'])
  ]);
  assert('confirm_after_cancel_blocked', 'Confirming a CANCELLED return record blocked', resConfirmAfterCancel.statusCode, 403);

  // =========================================================================
  // SECTION 9: CONCURRENCY & TRANSACTION SCENARIOS (SECTION 3 REQUIREMENTS)
  // =========================================================================
  // Scenario 1: Reporter confirms first (on ret-conc-1)
  await commitBatch(tokenAlice, [
    makeDocWrite('lost_found_posts/post-conc-1', createPostFields('post-conc-1', 'LOST', 'alice', 'EXT-2026-ALICE'), ['createdAt', 'updatedAt'])
  ]);
  await commitBatch(tokenAlice, [
    makeDocWrite('return_records/ret-conc-1', {
      postId: { stringValue: 'post-conc-1' }, reporterUid: { stringValue: 'alice' }, finderUid: { stringValue: 'bob' },
      reporterPublicId: { stringValue: 'EXT-2026-ALICE' }, finderPublicId: { stringValue: 'EXT-2026-BOB1' },
      status: { stringValue: 'PENDING' }, reporterConfirmed: { booleanValue: false }, finderConfirmed: { booleanValue: false }
    }, ['createdAt', 'updatedAt'])
  ]);

  const resTxReporterFirst = await executeConfirmationTransaction('alice', tokenAlice, 'ret-conc-1', 'post-conc-1', true);
  assert('tx_scenario_1_reporter_first', 'Transaction: Reporter confirms first (remains PENDING)', resTxReporterFirst.statusCode, 200);

  // Scenario 2: Finder confirms first (on ret-conc-2)
  await commitBatch(tokenAlice, [
    makeDocWrite('lost_found_posts/post-conc-2', createPostFields('post-conc-2', 'LOST', 'alice', 'EXT-2026-ALICE'), ['createdAt', 'updatedAt'])
  ]);
  await commitBatch(tokenAlice, [
    makeDocWrite('return_records/ret-conc-2', {
      postId: { stringValue: 'post-conc-2' }, reporterUid: { stringValue: 'alice' }, finderUid: { stringValue: 'bob' },
      reporterPublicId: { stringValue: 'EXT-2026-ALICE' }, finderPublicId: { stringValue: 'EXT-2026-BOB1' },
      status: { stringValue: 'PENDING' }, reporterConfirmed: { booleanValue: false }, finderConfirmed: { booleanValue: false }
    }, ['createdAt', 'updatedAt'])
  ]);

  const resTxFinderFirst = await executeConfirmationTransaction('bob', tokenBob, 'ret-conc-2', 'post-conc-2', false);
  assert('tx_scenario_2_finder_first', 'Transaction: Finder confirms first (remains PENDING)', resTxFinderFirst.statusCode, 200);

  // Scenario 3 & 5: Overlapping concurrent confirmation transactions with OCC collision & retry
  await commitBatch(tokenAlice, [
    makeDocWrite('lost_found_posts/post-conc-3', createPostFields('post-conc-3', 'LOST', 'alice', 'EXT-2026-ALICE'), ['createdAt', 'updatedAt'])
  ]);
  await commitBatch(tokenAlice, [
    makeDocWrite('return_records/ret-conc-3', {
      postId: { stringValue: 'post-conc-3' }, reporterUid: { stringValue: 'alice' }, finderUid: { stringValue: 'bob' },
      reporterPublicId: { stringValue: 'EXT-2026-ALICE' }, finderPublicId: { stringValue: 'EXT-2026-BOB1' },
      status: { stringValue: 'PENDING' }, reporterConfirmed: { booleanValue: false }, finderConfirmed: { booleanValue: false }
    }, ['createdAt', 'updatedAt'])
  ]);

  console.log('--- Launching simultaneous concurrent transactions (Alice & Bob on ret-conc-3) ---');
  const [txResAlice, txResBob] = await Promise.all([
    executeConfirmationTransaction('alice', tokenAlice, 'ret-conc-3', 'post-conc-3', true),
    executeConfirmationTransaction('bob', tokenBob, 'ret-conc-3', 'post-conc-3', false)
  ]);
  assert('tx_scenario_3_alice', 'Concurrent Transaction: Alice completed successfully', txResAlice.statusCode, 200);
  assert('tx_scenario_3_bob', 'Concurrent Transaction: Bob completed successfully (with retry)', txResBob.statusCode, 200);

  // Verify that both confirmations survived and finalization is atomic
  const getConc3Res = await getDocumentTx(tokenAlice, 'return_records/ret-conc-3');
  const conc3Doc = JSON.parse(getConc3Res.body);
  const c3Rep = conc3Doc.fields?.reporterConfirmed?.booleanValue === true;
  const c3Fin = conc3Doc.fields?.finderConfirmed?.booleanValue === true;
  const c3Stat = conc3Doc.fields?.status?.stringValue === 'CONFIRMED';
  assert('tx_scenario_3_both_survived', 'Both reporter and finder confirmations survived concurrent execution', (c3Rep && c3Fin && c3Stat) ? 200 : 500, 200);

  const getPost3Res = await getDocumentTx(tokenAlice, 'lost_found_posts/post-conc-3');
  const post3Doc = JSON.parse(getPost3Res.body);
  assert('tx_scenario_3_post_returned', 'Post transitioned to RETURNED via concurrent transaction', post3Doc.fields?.status?.stringValue === 'RETURNED' ? 200 : 500, 200);

  // Scenario 4: Duplicate confirmation requests (Idempotent success)
  const resDupAlice = await executeConfirmationTransaction('alice', tokenAlice, 'ret-conc-3', 'post-conc-3', true);
  assert('tx_scenario_4_duplicate', 'Duplicate confirmation transaction is idempotent success', resDupAlice.statusCode, 200);

  // Scenario 6: Missing return record safely rejected (403 or 404)
  const resMissingRet = await executeConfirmationTransaction('alice', tokenAlice, 'ret-nonexistent', 'post-conc-1', true);
  assert('tx_scenario_6_missing_return', 'Transaction on nonexistent return record safely fails', [403, 404].includes(resMissingRet.statusCode) ? 200 : 500, 200);

  // Scenario 7: Missing linked post safely rejected (403 or 404)
  const resMissingPost = await executeConfirmationTransaction('bob', tokenBob, 'ret-conc-1', 'post-nonexistent-99', false);
  assert('tx_scenario_7_missing_post', 'Transaction with missing linked post safely fails', [403, 404].includes(resMissingPost.statusCode) ? 200 : 500, 200);

  // Scenario 8: Mismatched post ID in return record vs request
  const resMismatchedPost = await executeConfirmationTransaction('bob', tokenBob, 'ret-conc-1', 'post-conc-2', false);
  assert('tx_scenario_8_mismatched_post', 'Transaction with mismatched post ID rejected with 403', resMismatchedPost.statusCode, 403);

  // Scenario 9: Mismatched participant identity (Eve is unauthorized)
  await commitBatch(tokenEve, [
    makeDocWrite('public_ids/EXT-2026-EVE1', { uid: { stringValue: 'eve' } }, ['createdAt'])
  ]);
  await commitBatch(tokenEve, [
    makeDocWrite('users/eve', { userId: { stringValue: 'eve' }, publicId: { stringValue: 'EXT-2026-EVE1' }, displayName: { stringValue: 'Eve' } }, ['createdAt', 'updatedAt'])
  ]);
  const resUnauthTx = await executeConfirmationTransaction('eve', tokenEve, 'ret-conc-1', 'post-conc-1', false);
  assert('tx_scenario_9_unauth_participant', 'Transaction by unauthorized participant rejected with 403', resUnauthTx.statusCode, 403);

  // Scenario 10: Already finalized records handled idempotently
  const resFinalizedTx = await executeConfirmationTransaction('bob', tokenBob, 'ret-conc-3', 'post-conc-3', false);
  assert('tx_scenario_10_already_finalized', 'Transaction on already finalized record handles idempotently', resFinalizedTx.statusCode, 200);

  // =========================================================================
  // SECTION 10: NON-OWNER CONFIRMATION ON FOUND POST
  // =========================================================================
  // Bob creates FOUND post (Bob is finder and owner; Alice is reporter and non-owner)
  await commitBatch(tokenBob, [
    makeDocWrite('lost_found_posts/post-found-10', createPostFields('post-found-10', 'FOUND', 'bob', 'EXT-2026-BOB1'), ['createdAt', 'updatedAt'])
  ]);
  await commitBatch(tokenBob, [
    makeDocWrite('return_records/ret-found-10', {
      postId: { stringValue: 'post-found-10' }, reporterUid: { stringValue: 'alice' }, finderUid: { stringValue: 'bob' },
      reporterPublicId: { stringValue: 'EXT-2026-ALICE' }, finderPublicId: { stringValue: 'EXT-2026-BOB1' },
      status: { stringValue: 'PENDING' }, reporterConfirmed: { booleanValue: false }, finderConfirmed: { booleanValue: false }
    }, ['createdAt', 'updatedAt'])
  ]);

  // Finder (Bob, owner) confirms first
  const resFoundFirst = await executeConfirmationTransaction('bob', tokenBob, 'ret-found-10', 'post-found-10', false);
  assert('found_flow_finder_first', 'Finder (owner) confirms first on FOUND post', resFoundFirst.statusCode, 200);

  // Reporter (Alice, non-owner) confirms second in transaction -> transitions non-owned FOUND post to RETURNED
  const resFoundSecond = await executeConfirmationTransaction('alice', tokenAlice, 'ret-found-10', 'post-found-10', true);
  assert('found_flow_non_owner_second', 'Non-owner reporter confirms second and transitions FOUND post to RETURNED', resFoundSecond.statusCode, 200);

  const getFound10Post = await getDocumentTx(tokenBob, 'lost_found_posts/post-found-10');
  const found10Doc = JSON.parse(getFound10Post.body);
  assert('found_flow_post_returned', 'FOUND post verified in RETURNED status', found10Doc.fields?.status?.stringValue === 'RETURNED' ? 200 : 500, 200);

  // =========================================================================
  // SECTION 11: ATOMIC FAILURE INTEGRITY (NEITHER DOCUMENT MODIFIED)
  // =========================================================================
  await commitBatch(tokenAlice, [
    makeDocWrite('lost_found_posts/post-atomic-guard', createPostFields('post-atomic-guard', 'LOST', 'alice', 'EXT-2026-ALICE'), ['createdAt', 'updatedAt'])
  ]);
  await commitBatch(tokenAlice, [
    makeDocWrite('return_records/ret-atomic-guard', {
      postId: { stringValue: 'post-atomic-guard' }, reporterUid: { stringValue: 'alice' }, finderUid: { stringValue: 'bob' },
      reporterPublicId: { stringValue: 'EXT-2026-ALICE' }, finderPublicId: { stringValue: 'EXT-2026-BOB1' },
      status: { stringValue: 'PENDING' }, reporterConfirmed: { booleanValue: false }, finderConfirmed: { booleanValue: false }
    }, ['createdAt', 'updatedAt'])
  ]);

  // Alice confirms first
  await commitBatch(tokenAlice, [
    makeDocWrite('return_records/ret-atomic-guard', {
      reporterConfirmed: { booleanValue: true }
    }, ['reporterConfirmedAt', 'updatedAt'], null, ['reporterConfirmed'])
  ]);

  // Submit batch where return record is validly CONFIRMED but post update has illegal injected field
  const resAtomicFail = await commitBatch(tokenBob, [
    makeDocWrite('return_records/ret-atomic-guard', {
      reporterConfirmed: { booleanValue: true }, finderConfirmed: { booleanValue: true },
      status: { stringValue: 'CONFIRMED' }
    }, ['finderConfirmedAt', 'returnedAt', 'updatedAt'], null, ['reporterConfirmed', 'finderConfirmed', 'status']),
    makeDocWrite('lost_found_posts/post-atomic-guard', {
      status: { stringValue: 'RETURNED' }, returnId: { stringValue: 'ret-atomic-guard' },
      returnedByPublicId: { stringValue: 'EXT-2026-BOB1' }, returnedToPublicId: { stringValue: 'EXT-2026-ALICE' },
      unauthorizedMaliciousField: { stringValue: 'exploit' }
    }, ['returnedAt', 'updatedAt'], null, ['status', 'returnId', 'returnedByPublicId', 'returnedToPublicId', 'unauthorizedMaliciousField'])
  ]);
  assert('atomic_failure_rejected', 'Batch write with unauthorized field rejected (status 403)', resAtomicFail.statusCode, 403);

  // Verify return record remained in PENDING status
  const getRetGuardRes = await getDocumentTx(tokenAlice, 'return_records/ret-atomic-guard');
  const retGuardDoc = JSON.parse(getRetGuardRes.body);
  assert('atomic_failure_return_clean', 'Return record remained in PENDING status after batch failure', retGuardDoc.fields?.status?.stringValue === 'PENDING' ? 200 : 500, 200);

  // Verify post remained in ACTIVE status
  const getPostGuardRes = await getDocumentTx(tokenAlice, 'lost_found_posts/post-atomic-guard');
  const postGuardDoc = JSON.parse(getPostGuardRes.body);
  assert('atomic_failure_post_clean', 'Post remained in ACTIVE status after batch failure', postGuardDoc.fields?.status?.stringValue === 'ACTIVE' ? 200 : 500, 200);

  // =========================================================================
  // SECTION 12: PHASE 3B FOUNDATION COMPATIBILITY & QUERY RULES
  // =========================================================================
  async function runQuery(token, structuredQuery) {
    return request({
      hostname: '127.0.0.1', port: 8080,
      path: '/v1/projects/demo-exitsense/databases/(default)/documents:runQuery',
      method: 'POST',
      headers: {
        'Authorization': `Bearer ${token}`,
        'Content-Type': 'application/json'
      }
    }, { structuredQuery });
  }

  // 12a. Post with non-whitelisted location.placeTag rejected, approximate location allowed
  const badPlaceTagFields = createPostFields('post-placetag-bad', 'LOST', 'alice', 'EXT-2026-ALICE');
  badPlaceTagFields.location.mapValue.fields.placeTag = { stringValue: 'Hotel Lobby' };
  const resBadPlaceTag = await commitBatch(tokenAlice, [
    makeDocWrite('lost_found_posts/post-placetag-bad', badPlaceTagFields, ['createdAt', 'updatedAt'])
  ]);
  assert('p3b_placetag_rejected', 'Post with location.placeTag rejected (Status: 403)', resBadPlaceTag.statusCode, 403);

  const approxLocFields = createPostFields('post-approx-ok', 'LOST', 'alice', 'EXT-2026-ALICE');
  approxLocFields.location.mapValue.fields = {
    latitude: { doubleValue: 37.77 },
    longitude: { doubleValue: -122.42 },
    displayName: { stringValue: 'Union Square • Hotel Lobby' }
  };
  const resApproxOk = await commitBatch(tokenAlice, [
    makeDocWrite('lost_found_posts/post-approx-ok', approxLocFields, ['createdAt', 'updatedAt'])
  ]);
  assert('p3b_approx_location_allowed', 'Post with rounded coordinates and folded displayName allowed (Status: 200)', resApproxOk.statusCode, 200);

  // 12b. Deterministic conversation ID deduplication & participant query
  const detConvId = 'post-approx-ok_bob';
  const resDetConv = await commitBatch(tokenBob, [
    makeDocWrite(`conversations/${detConvId}`, {
      conversationId: { stringValue: detConvId },
      postId: { stringValue: 'post-approx-ok' },
      participantUids: { arrayValue: { values: [{ stringValue: 'alice' }, { stringValue: 'bob' }] } },
      participantPublicIds: { arrayValue: { values: [{ stringValue: 'EXT-2026-ALICE' }, { stringValue: 'EXT-2026-BOB1' }] } },
      status: { stringValue: 'ACTIVE' }
    }, ['createdAt', 'updatedAt'])
  ]);
  assert('p3b_det_conv_create', 'Deterministic conversation create allowed (Status: 200)', resDetConv.statusCode, 200);

  const resDetConvDup = await commitBatch(tokenBob, [
    makeDocWrite(`conversations/${detConvId}`, {
      conversationId: { stringValue: detConvId },
      postId: { stringValue: 'post-approx-ok' },
      participantUids: { arrayValue: { values: [{ stringValue: 'alice' }, { stringValue: 'bob' }] } },
      participantPublicIds: { arrayValue: { values: [{ stringValue: 'EXT-2026-ALICE' }, { stringValue: 'EXT-2026-BOB1' }] } },
      status: { stringValue: 'ACTIVE' }
    }, ['createdAt', 'updatedAt'])
  ]);
  assert('p3b_det_conv_dup_blocked', 'Duplicate overwrite on existing deterministic conversation blocked (Status: 403)', resDetConvDup.statusCode, 403);

  const resConvQueryBob = await runQuery(tokenBob, {
    from: [{ collectionId: 'conversations' }],
    where: {
      fieldFilter: {
        field: { fieldPath: 'participantUids' },
        op: 'ARRAY_CONTAINS',
        value: { stringValue: 'bob' }
      }
    }
  });
  assert('p3b_conv_query_participant', 'Participant array-contains query on conversations allowed (Status: 200)', resConvQueryBob.statusCode, 200);

  // 12c. Return record owner queries (used by observeReturnRecordsForPost) vs unfiltered query
  const resRetQueryReporter = await runQuery(tokenAlice, {
    from: [{ collectionId: 'return_records' }],
    where: {
      fieldFilter: {
        field: { fieldPath: 'reporterUid' },
        op: 'EQUAL',
        value: { stringValue: 'alice' }
      }
    }
  });
  assert('p3b_ret_query_reporter', 'Reporter return_records query allowed (Status: 200)', resRetQueryReporter.statusCode, 200);

  const resRetQueryFinder = await runQuery(tokenBob, {
    from: [{ collectionId: 'return_records' }],
    where: {
      fieldFilter: {
        field: { fieldPath: 'finderUid' },
        op: 'EQUAL',
        value: { stringValue: 'bob' }
      }
    }
  });
  assert('p3b_ret_query_finder', 'Finder return_records query allowed (Status: 200)', resRetQueryFinder.statusCode, 200);

  const resRetQueryUnfiltered = await runQuery(tokenEve, {
    from: [{ collectionId: 'return_records' }]
  });
  assert('p3b_ret_query_unfiltered_blocked', 'Unfiltered query on return_records blocked (Status: 403)', resRetQueryUnfiltered.statusCode, 403);

  // =========================================================================
  // SECTION 13: Phase 3D — Conversation Access, Messaging & Mutual Handover
  // =========================================================================
  console.log('\n--- Section 13: Phase 3D Conversation Access & Two-Party Handover ---');

  // Setup LOST post (owned by alice) and FOUND post (owned by charlie) in valid ACTIVE status
  await commitBatch(tokenAlice, [
    makeDocWrite(
      'lost_found_posts/p3d-lost-1',
      createPostFields('p3d-lost-1', 'LOST', 'alice', 'EXT-2026-ALICE', 'ACTIVE'),
      ['createdAt', 'updatedAt']
    )
  ]);
  await commitBatch(tokenCharlie, [
    makeDocWrite(
      'lost_found_posts/p3d-found-1',
      createPostFields('p3d-found-1', 'FOUND', 'charlie', 'EXT-2026-CHARLIE', 'ACTIVE'),
      ['createdAt', 'updatedAt']
    )
  ]);

  // Create conversation p3d-conv-lost between alice & bob
  const resP3dConvLost = await commitBatch(tokenBob, [
    makeDocWrite('conversations/p3d-conv-lost', {
      conversationId: { stringValue: 'p3d-conv-lost' },
      postId: { stringValue: 'p3d-lost-1' },
      participantUids: { arrayValue: { values: [{ stringValue: 'alice' }, { stringValue: 'bob' }] } },
      participantPublicIds: { arrayValue: { values: [{ stringValue: 'EXT-2026-ALICE' }, { stringValue: 'EXT-2026-BOB1' }] } },
      status: { stringValue: 'ACTIVE' }
    }, ['createdAt', 'updatedAt'])
  ]);
  assert('p3d_conv_lost_create', 'Participant conversation create for LOST post allowed (Status: 200)', resP3dConvLost.statusCode, 200);

  // Non-participant eve cannot read conversation
  const resP3dNonPartReadConv = await getDocumentTx(tokenEve, 'conversations/p3d-conv-lost');
  assert('p3d_non_part_read_conv_blocked', 'Non-participant read on conversation blocked (Status: 403)', resP3dNonPartReadConv.statusCode, 403);

  // Authorized participant bob sends atomic batch message + preview
  const resP3dSendMsg = await commitBatch(tokenBob, [
    makeDocWrite('conversations/p3d-conv-lost/messages/p3d-msg-1', {
      messageId: { stringValue: 'p3d-msg-1' },
      conversationId: { stringValue: 'p3d-conv-lost' },
      senderUid: { stringValue: 'bob' },
      senderPublicId: { stringValue: 'EXT-2026-BOB1' },
      text: { stringValue: 'Found near main entrance, ready for handover.' }
    }, ['createdAt']),
    makeDocWrite('conversations/p3d-conv-lost', {
      lastMessageId: { stringValue: 'p3d-msg-1' },
      lastMessage: { stringValue: 'Found near main entrance, ready for handover.' },
      lastMessageSenderUid: { stringValue: 'bob' }
    }, ['lastMessageTimestamp', 'updatedAt'], { exists: true }, [
      'lastMessageId', 'lastMessage', 'lastMessageSenderUid', 'lastMessageTimestamp', 'updatedAt'
    ])
  ]);
  assert('p3d_part_send_msg_ok', 'Participant atomic message + preview batch allowed (Status: 200)', resP3dSendMsg.statusCode, 200);

  // Non-participant eve cannot read messages or send message
  const resP3dNonPartReadMsg = await getDocumentTx(tokenEve, 'conversations/p3d-conv-lost/messages/p3d-msg-1');
  assert('p3d_non_part_read_msg_blocked', 'Non-participant read on conversation message blocked (Status: 403)', resP3dNonPartReadMsg.statusCode, 403);

  const resP3dNonPartSendMsg = await commitBatch(tokenEve, [
    makeDocWrite('conversations/p3d-conv-lost/messages/p3d-msg-eve', {
      messageId: { stringValue: 'p3d-msg-eve' },
      conversationId: { stringValue: 'p3d-conv-lost' },
      senderUid: { stringValue: 'eve' },
      senderPublicId: { stringValue: 'EXT-2026-EVE1' },
      text: { stringValue: 'Unauthorized injection' }
    }, ['createdAt'])
  ]);
  assert('p3d_non_part_send_msg_blocked', 'Non-participant send message blocked (Status: 403)', resP3dNonPartSendMsg.statusCode, 403);

  // Participant cannot spoof senderUid or mutate sent messages
  const resP3dMsgSpoof = await commitBatch(tokenBob, [
    makeDocWrite('conversations/p3d-conv-lost/messages/p3d-msg-spoof', {
      messageId: { stringValue: 'p3d-msg-spoof' },
      conversationId: { stringValue: 'p3d-conv-lost' },
      senderUid: { stringValue: 'alice' },
      senderPublicId: { stringValue: 'EXT-2026-ALICE' },
      text: { stringValue: 'Spoofed sender' }
    }, ['createdAt'])
  ]);
  assert('p3d_msg_sender_spoof_blocked', 'Participant senderUid spoof blocked (Status: 403)', resP3dMsgSpoof.statusCode, 403);

  const resP3dMsgEdit = await commitBatch(tokenBob, [
    makeDocWrite('conversations/p3d-conv-lost/messages/p3d-msg-1', {
      text: { stringValue: 'Edited text' }
    }, [], { exists: true }, ['text'])
  ]);
  assert('p3d_msg_immutable_blocked', 'Editing immutable message blocked (Status: 403)', resP3dMsgEdit.statusCode, 403);

  // Role mapping validation on LOST post: owner (alice) must be reporterUid, responder (bob) must be finderUid
  const resP3dLostBadRole = await commitBatch(tokenBob, [
    makeDocWrite('return_records/p3d-ret-bad-lost', {
      returnId: { stringValue: 'p3d-ret-bad-lost' },
      postId: { stringValue: 'p3d-lost-1' },
      reporterUid: { stringValue: 'bob' },
      finderUid: { stringValue: 'alice' },
      reporterPublicId: { stringValue: 'EXT-2026-BOB1' },
      finderPublicId: { stringValue: 'EXT-2026-ALICE' },
      reporterConfirmed: { booleanValue: false },
      finderConfirmed: { booleanValue: false },
      status: { stringValue: 'PENDING' }
    }, ['createdAt', 'updatedAt'])
  ]);
  assert('p3d_lost_role_mismatch_blocked', 'Swapped reporter/finder roles on LOST post blocked (Status: 403)', resP3dLostBadRole.statusCode, 403);

  const resP3dLostValidCreate = await commitBatch(tokenBob, [
    makeDocWrite('return_records/p3d-ret-lost', {
      returnId: { stringValue: 'p3d-ret-lost' },
      postId: { stringValue: 'p3d-lost-1' },
      reporterUid: { stringValue: 'alice' },
      finderUid: { stringValue: 'bob' },
      reporterPublicId: { stringValue: 'EXT-2026-ALICE' },
      finderPublicId: { stringValue: 'EXT-2026-BOB1' },
      reporterConfirmed: { booleanValue: false },
      finderConfirmed: { booleanValue: false },
      status: { stringValue: 'PENDING' }
    }, ['createdAt', 'updatedAt'])
  ]);
  assert('p3d_lost_role_valid_create', 'Correct reporter/finder return record create on LOST post allowed (Status: 200)', resP3dLostValidCreate.statusCode, 200);

  // Finder cannot confirm on behalf of Reporter
  const resP3dCrossPartySpoof = await commitBatch(tokenBob, [
    makeDocWrite('return_records/p3d-ret-lost', {
      reporterConfirmed: { booleanValue: true },
      finderConfirmed: { booleanValue: true },
      status: { stringValue: 'CONFIRMED' }
    }, ['reporterConfirmedAt', 'finderConfirmedAt', 'returnedAt', 'updatedAt'], { exists: true }, [
      'reporterConfirmed', 'finderConfirmed', 'status'
    ])
  ]);
  assert('p3d_cross_party_confirm_blocked', 'Single participant cannot confirm both sides (Status: 403)', resP3dCrossPartySpoof.statusCode, 403);

  // First confirmation (bob as Finder) keeps return PENDING
  const resP3dFirstConfirm = await executeConfirmationTransaction('bob', tokenBob, 'p3d-ret-lost', 'p3d-lost-1', false);
  assert('p3d_first_confirm_ok', 'First confirmation by Finder allowed (Status: 200)', resP3dFirstConfirm.statusCode, 200);
  const afterFirstRet = JSON.parse((await getDocumentTx(tokenBob, 'return_records/p3d-ret-lost')).body);
  assert('p3d_first_confirm_stays_pending', 'Status remains PENDING after 1/2 confirmation', afterFirstRet.fields?.status?.stringValue, 'PENDING');

  // Second confirmation (alice as Reporter) atomically finalizes CONFIRMED + RETURNED
  const resP3dSecondConfirm = await executeConfirmationTransaction('alice', tokenAlice, 'p3d-ret-lost', 'p3d-lost-1', true);
  assert('p3d_second_confirm_ok', 'Second mutual confirmation atomically allowed (Status: 200)', resP3dSecondConfirm.statusCode, 200);
  const afterSecondPost = JSON.parse((await getDocumentTx(tokenAlice, 'lost_found_posts/p3d-lost-1')).body);
  assert('p3d_second_confirm_post_returned', 'Linked post status atomically updated to RETURNED', afterSecondPost.fields?.status?.stringValue, 'RETURNED');

  // Cannot cancel already CONFIRMED return record
  const resP3dCancelConfirmed = await commitBatch(tokenBob, [
    makeDocWrite('return_records/p3d-ret-lost', {
      status: { stringValue: 'CANCELLED' },
      returnedAt: { nullValue: null }
    }, ['updatedAt'], { exists: true }, ['status', 'returnedAt'])
  ]);
  assert('p3d_cancel_confirmed_blocked', 'Cancelling CONFIRMED return record blocked (Status: 403)', resP3dCancelConfirmed.statusCode, 403);

  // Closing conversation now allowed because post is RETURNED; closed conversation blocks new messages
  const resP3dCloseConv = await commitBatch(tokenAlice, [
    makeDocWrite('conversations/p3d-conv-lost', {
      status: { stringValue: 'CLOSED' }
    }, ['updatedAt'], { exists: true }, ['status'])
  ]);
  assert('p3d_close_conv_after_returned_ok', 'Closing conversation after post RETURNED allowed (Status: 200)', resP3dCloseConv.statusCode, 200);

  const resP3dSendAfterClose = await commitBatch(tokenAlice, [
    makeDocWrite('conversations/p3d-conv-lost/messages/p3d-msg-closed', {
      messageId: { stringValue: 'p3d-msg-closed' },
      conversationId: { stringValue: 'p3d-conv-lost' },
      senderUid: { stringValue: 'alice' },
      senderPublicId: { stringValue: 'EXT-2026-ALICE' },
      text: { stringValue: 'Should fail on closed conversation' }
    }, ['createdAt'])
  ]);
  assert('p3d_send_closed_conv_blocked', 'Sending message in CLOSED conversation blocked (Status: 403)', resP3dSendAfterClose.statusCode, 403);

  // Role mapping validation on FOUND post: owner (charlie) must be finderUid, responder (alice) must be reporterUid
  const resP3dFoundBadRole = await commitBatch(tokenAlice, [
    makeDocWrite('return_records/p3d-ret-bad-found', {
      returnId: { stringValue: 'p3d-ret-bad-found' },
      postId: { stringValue: 'p3d-found-1' },
      reporterUid: { stringValue: 'charlie' },
      finderUid: { stringValue: 'alice' },
      reporterPublicId: { stringValue: 'EXT-2026-CHARLIE' },
      finderPublicId: { stringValue: 'EXT-2026-ALICE' },
      reporterConfirmed: { booleanValue: false },
      finderConfirmed: { booleanValue: false },
      status: { stringValue: 'PENDING' }
    }, ['createdAt', 'updatedAt'])
  ]);
  assert('p3d_found_role_mismatch_blocked', 'Swapped roles on FOUND post blocked (Status: 403)', resP3dFoundBadRole.statusCode, 403);

  const resP3dFoundValidCreate = await commitBatch(tokenAlice, [
    makeDocWrite('return_records/p3d-ret-found', {
      returnId: { stringValue: 'p3d-ret-found' },
      postId: { stringValue: 'p3d-found-1' },
      reporterUid: { stringValue: 'alice' },
      finderUid: { stringValue: 'charlie' },
      reporterPublicId: { stringValue: 'EXT-2026-ALICE' },
      finderPublicId: { stringValue: 'EXT-2026-CHARLIE' },
      reporterConfirmed: { booleanValue: false },
      finderConfirmed: { booleanValue: false },
      status: { stringValue: 'PENDING' }
    }, ['createdAt', 'updatedAt'])
  ]);
  assert('p3d_found_role_valid_create', 'Correct reporter/finder return record create on FOUND post allowed (Status: 200)', resP3dFoundValidCreate.statusCode, 200);

  const resP3dCancelPending = await commitBatch(tokenAlice, [
    makeDocWrite('return_records/p3d-ret-found', {
      status: { stringValue: 'CANCELLED' },
      returnedAt: { nullValue: null }
    }, ['updatedAt'], { exists: true }, ['status', 'returnedAt'])
  ]);
  assert('p3d_cancel_pending_ok', 'Cancelling PENDING return record allowed (Status: 200)', resP3dCancelPending.statusCode, 200);

  // =========================================================================
  // SECTION 14: Phase 3F — Account Deletion PII Scrub & Audit Protections
  // =========================================================================
  console.log('\n--- Section 14: Phase 3F Account Deletion PII Scrub & Protections ---');

  const resP3fScrubProfile = await commitBatch(tokenEve, [
    makeDocWrite('users/eve', {
      displayName: { stringValue: 'Deleted User' },
      name: { nullValue: null },
      email: { nullValue: null },
      photoUrl: { nullValue: null },
      phoneNumber: { nullValue: null },
      emergencyContact: { nullValue: null },
      nationality: { nullValue: null }
    }, ['updatedAt'], { exists: true }, [
      'displayName', 'name', 'email', 'photoUrl', 'phoneNumber', 'emergencyContact', 'nationality'
    ])
  ]);
  assert('p3f_profile_scrub_pii_ok', 'Owner PII scrub on /users/{uid} via server timestamp update allowed (Status: 200)', resP3fScrubProfile.statusCode, 200);

  const resP3fUserDelete = await commitBatch(tokenEve, [
    { delete: 'projects/demo-exitsense/databases/(default)/documents/users/eve' }
  ]);
  assert('p3f_user_hard_delete_blocked', 'Client hard delete on /users/{uid} remains blocked (Status: 403)', resP3fUserDelete.statusCode, 403);

  const resP3fDeleteActivePost = await commitBatch(tokenAlice, [
    makeDocWrite(
      'lost_found_posts/p3f-del-active',
      createPostFields('p3f-del-active', 'LOST', 'alice', 'EXT-2026-ALICE', 'ACTIVE'),
      ['createdAt', 'updatedAt']
    )
  ]);
  assert('p3f_create_del_active', 'Create ACTIVE post for deletion verification (Status: 200)', resP3fDeleteActivePost.statusCode, 200);

  const resP3fDeleteOwnActivePost = await commitBatch(tokenAlice, [
    { delete: 'projects/demo-exitsense/databases/(default)/documents/lost_found_posts/p3f-del-active' }
  ]);
  assert('p3f_delete_own_active_post_ok', 'Owner delete of ACTIVE post during account deletion allowed (Status: 200)', resP3fDeleteOwnActivePost.statusCode, 200);

  const resP3fDeleteReturnedPost = await commitBatch(tokenAlice, [
    { delete: 'projects/demo-exitsense/databases/(default)/documents/lost_found_posts/p3d-lost-1' }
  ]);
  assert('p3f_delete_returned_post_blocked', 'Deleting RETURNED post remains blocked to preserve handover trail (Status: 403)', resP3fDeleteReturnedPost.statusCode, 403);

  // =========================================================================
  // SECTION 15: PHASE 3H — PUBLIC_IDS PRIVACY & ORPHAN-SAFE ACCOUNT DELETION
  // =========================================================================
  console.log('\n--- Section 15: Phase 3H Identity Privacy & Orphan-Safe Account Deletion ---');

  // 15a. /public_ids/{publicId} must reject third-party reads and collection queries
  const resP3hPidOwnerGet = await getDocumentTx(tokenAlice, 'public_ids/EXT-2026-ALICE');
  assert('p3h_pid_owner_get_ok', 'Owner can read own /public_ids mapping (Status: 200)', resP3hPidOwnerGet.statusCode, 200);

  const resP3hPidOtherGet = await getDocumentTx(tokenBob, 'public_ids/EXT-2026-ALICE');
  assert('p3h_pid_other_get_blocked', 'Non-owner cannot read /public_ids mapping to resolve UID (Status: 403)', resP3hPidOtherGet.statusCode, 403);

  const resP3hPidList = await runQuery(tokenAlice, {
    from: [{ collectionId: 'public_ids' }],
    limit: 5
  });
  assert('p3h_pid_list_blocked', 'Listing /public_ids collection blocked for all clients (Status: 403)', resP3hPidList.statusCode, 403);

  // New user provisioning with create-first reservation under strict owner-only /public_ids
  const tokenFrank = makeToken('frank');
  const resP3hFrankPidCreate = await commitBatch(tokenFrank, [
    makeDocWrite('public_ids/EXT-2026-FRANK', { uid: { stringValue: 'frank' } }, ['createdAt'])
  ]);
  assert('p3h_frank_pid_create_ok', 'New user reserves unclaimed /public_ids doc without pre-read (Status: 200)', resP3hFrankPidCreate.statusCode, 200);

  const resP3hFrankUserCreate = await commitBatch(tokenFrank, [
    makeDocWrite('users/frank', {
      userId: { stringValue: 'frank' },
      publicId: { stringValue: 'EXT-2026-FRANK' },
      displayName: { stringValue: 'ExitSense Member' }
    }, ['createdAt', 'updatedAt'])
  ]);
  assert('p3h_frank_user_create_ok', 'Server rule can still verify /public_ids/{id} on /users/{uid} create (Status: 200)', resP3hFrankUserCreate.statusCode, 200);

  // 15b. Shared ACTIVE post with conversation & PENDING return: owner closes & anonymizes instead of orphaning
  const p3hSharedPost = createPostFields('p3h-shared-post', 'LOST', 'alice', 'EXT-2026-ALICE', 'ACTIVE');
  const resP3hSharedPostCreate = await commitBatch(tokenAlice, [
    makeDocWrite('lost_found_posts/p3h-shared-post', p3hSharedPost, ['createdAt', 'updatedAt'])
  ]);
  assert('p3h_shared_post_create_ok', 'Alice creates shared ACTIVE post (Status: 200)', resP3hSharedPostCreate.statusCode, 200);

  const resP3hSharedConvSetup = await commitBatch(tokenBob, [
    makeDocWrite('conversations/p3h-conv-shared', {
      conversationId: { stringValue: 'p3h-conv-shared' },
      postId: { stringValue: 'p3h-shared-post' },
      participantUids: { arrayValue: { values: [{ stringValue: 'alice' }, { stringValue: 'bob' }] } },
      participantPublicIds: { arrayValue: { values: [{ stringValue: 'EXT-2026-ALICE' }, { stringValue: 'EXT-2026-BOB1' }] } },
      status: { stringValue: 'ACTIVE' }
    }, ['createdAt', 'updatedAt']),
    makeDocWrite('return_records/p3h-ret-shared', {
      returnId: { stringValue: 'p3h-ret-shared' },
      postId: { stringValue: 'p3h-shared-post' },
      reporterUid: { stringValue: 'alice' },
      finderUid: { stringValue: 'bob' },
      reporterPublicId: { stringValue: 'EXT-2026-ALICE' },
      finderPublicId: { stringValue: 'EXT-2026-BOB1' },
      reporterConfirmed: { booleanValue: false },
      finderConfirmed: { booleanValue: false },
      status: { stringValue: 'PENDING' }
    }, ['createdAt', 'updatedAt'])
  ]);
  assert('p3h_shared_conv_setup_ok', 'Bob starts conversation and PENDING return on shared post (Status: 200)', resP3hSharedConvSetup.statusCode, 200);

  const resP3hSharedMsgSetup = await commitBatch(tokenBob, [
    makeDocWrite('conversations/p3h-conv-shared/messages/p3h-msg-1', {
      messageId: { stringValue: 'p3h-msg-1' },
      conversationId: { stringValue: 'p3h-conv-shared' },
      senderUid: { stringValue: 'bob' },
      senderPublicId: { stringValue: 'EXT-2026-BOB1' },
      text: { stringValue: 'Found your keys near station' }
    }, ['createdAt']),
    makeDocWrite('conversations/p3h-conv-shared', {
      lastMessageId: { stringValue: 'p3h-msg-1' },
      lastMessage: { stringValue: 'Found your keys near station' },
      lastMessageSenderUid: { stringValue: 'bob' }
    }, ['lastMessageTimestamp', 'updatedAt'], { exists: true }, [
      'lastMessageId', 'lastMessage', 'lastMessageSenderUid', 'lastMessageTimestamp', 'updatedAt'
    ])
  ]);
  assert('p3h_shared_msg_setup_ok', 'Bob sends atomic message + preview on shared post conversation (Status: 200)', resP3hSharedMsgSetup.statusCode, 200);

  // While post is ACTIVE, closing conversation prematurely is still blocked
  const resP3hPrematureClose = await commitBatch(tokenBob, [
    makeDocWrite('conversations/p3h-conv-shared', {
      status: { stringValue: 'CLOSED' }
    }, ['updatedAt'], null, ['status', 'updatedAt'])
  ]);
  assert('p3h_close_conv_while_active_blocked', 'Closing conversation while parent post is ACTIVE remains blocked (Status: 403)', resP3hPrematureClose.statusCode, 403);

  // Alice executes account deletion cleanup: cancel PENDING return + close & anonymize shared post
  const resP3hCancelPending = await commitBatch(tokenAlice, [
    makeDocWrite('return_records/p3h-ret-shared', {
      status: { stringValue: 'CANCELLED' }
    }, ['updatedAt'], null, ['status', 'updatedAt'])
  ]);
  assert('p3h_cancel_pending_return_ok', 'Deleting owner cancels PENDING return record (Status: 200)', resP3hCancelPending.statusCode, 200);

  const resP3hCloseAndAnonymize = await commitBatch(tokenAlice, [
    makeDocWrite('lost_found_posts/p3h-shared-post', {
      status: { stringValue: 'CLOSED' },
      posterDisplayName: { stringValue: 'Deleted User' }
    }, ['updatedAt'], null, ['status', 'posterDisplayName', 'updatedAt'])
  ]);
  assert('p3h_close_anonymize_shared_post_ok', 'Owner closes and anonymizes shared ACTIVE post instead of deleting (Status: 200)', resP3hCloseAndAnonymize.statusCode, 200);

  // Surviving participant (Bob) retains read access to conversation & messages and can now CLOSE thread
  const resP3hBobReadConv = await getDocumentTx(tokenBob, 'conversations/p3h-conv-shared');
  assert('p3h_surviving_peer_read_conv_ok', 'Surviving peer can still read conversation after owner closes/anonymizes post (Status: 200)', resP3hBobReadConv.statusCode, 200);

  const resP3hBobReadMsg = await getDocumentTx(tokenBob, 'conversations/p3h-conv-shared/messages/p3h-msg-1');
  assert('p3h_surviving_peer_read_msg_ok', 'Surviving peer can still read messages (Status: 200)', resP3hBobReadMsg.statusCode, 200);

  // Surviving participant can ARCHIVE thread first and then CLOSE thread cleanly
  const resP3hBobArchiveConv = await commitBatch(tokenBob, [
    makeDocWrite('conversations/p3h-conv-shared', {
      status: { stringValue: 'ARCHIVED' }
    }, ['updatedAt'], null, ['status', 'updatedAt'])
  ]);
  assert('p3h_surviving_peer_archive_conv_ok', 'Surviving peer can ARCHIVE conversation cleanly (Status: 200)', resP3hBobArchiveConv.statusCode, 200);

  const resP3hBobCloseConv = await commitBatch(tokenBob, [
    makeDocWrite('conversations/p3h-conv-shared', {
      status: { stringValue: 'CLOSED' }
    }, ['updatedAt'], null, ['status', 'updatedAt'])
  ]);
  assert('p3h_surviving_peer_close_conv_ok', 'Surviving peer can now CLOSE conversation after post becomes CLOSED (Status: 200)', resP3hBobCloseConv.statusCode, 200);

  // Non-participant Eve still cannot close or read the conversation
  const resP3hEveCloseBlocked = await commitBatch(tokenEve, [
    makeDocWrite('conversations/p3h-conv-shared', {
      status: { stringValue: 'CLOSED' }
    }, ['updatedAt'], null, ['status', 'updatedAt'])
  ]);
  assert('p3h_non_participant_close_blocked', 'Non-participant closing conversation blocked (Status: 403)', resP3hEveCloseBlocked.statusCode, 403);

  // Orphaned fallback: create post + conversation, delete post, then verify participant can CLOSE conversation
  const p3hOrphanPost = createPostFields('p3h-orphan-post', 'LOST', 'alice', 'EXT-2026-ALICE', 'ACTIVE');
  const resP3hOrphanPostCreate = await commitBatch(tokenAlice, [
    makeDocWrite('lost_found_posts/p3h-orphan-post', p3hOrphanPost, ['createdAt', 'updatedAt'])
  ]);
  assert('p3h_orphan_post_create_ok', 'Create temporary post for orphan-close fallback test (Status: 200)', resP3hOrphanPostCreate.statusCode, 200);

  const resP3hOrphanCreate = await commitBatch(tokenBob, [
    makeDocWrite('conversations/p3h-conv-orphan', {
      conversationId: { stringValue: 'p3h-conv-orphan' },
      postId: { stringValue: 'p3h-orphan-post' },
      participantUids: { arrayValue: { values: [{ stringValue: 'alice' }, { stringValue: 'bob' }] } },
      participantPublicIds: { arrayValue: { values: [{ stringValue: 'EXT-2026-ALICE' }, { stringValue: 'EXT-2026-BOB1' }] } },
      status: { stringValue: 'ACTIVE' }
    }, ['createdAt', 'updatedAt'])
  ]);
  assert('p3h_orphan_conv_create_ok', 'Orphan test conversation setup allowed (Status: 200)', resP3hOrphanCreate.statusCode, 200);

  const resP3hOrphanPostDelete = await commitBatch(tokenAlice, [
    { delete: 'projects/demo-exitsense/databases/(default)/documents/lost_found_posts/p3h-orphan-post' }
  ]);
  assert('p3h_orphan_post_delete_ok', 'Delete parent post to simulate legacy orphan thread (Status: 200)', resP3hOrphanPostDelete.statusCode, 200);

  const resP3hOrphanClose = await commitBatch(tokenBob, [
    makeDocWrite('conversations/p3h-conv-orphan', {
      status: { stringValue: 'CLOSED' }
    }, ['updatedAt'], null, ['status', 'updatedAt'])
  ]);
  assert('p3h_orphan_conv_close_ok', 'Surviving peer can CLOSE conversation when parent post is missing (Status: 200)', resP3hOrphanClose.statusCode, 200);

  // =========================================================================
  // SECTION 16: PHASE 3I — IDENTITY CONSISTENCY & PUBLIC_ID IMMUTABILITY
  // =========================================================================
  console.log('\n--- Section 16: Phase 3I Public ID Ownership & Immutability ---');

  // Changing an existing user's valid publicId to another reservation must remain blocked
  const resP3iNewPid = await commitBatch(tokenAlice, [
    makeDocWrite('public_ids/EXT-2026-ALIC2', { uid: { stringValue: 'alice' } }, ['createdAt'])
  ]);
  assert('p3i_new_pid_create_ok', 'Create second public_ids doc for immutability test (Status: 200)', resP3iNewPid.statusCode, 200);

  const resP3iChangePidBlocked = await commitBatch(tokenAlice, [
    makeDocWrite('users/alice', {
      publicId: { stringValue: 'EXT-2026-ALIC2' }
    }, ['updatedAt'], null, ['publicId', 'updatedAt'])
  ]);
  assert('p3i_change_valid_public_id_blocked', 'Changing an already-valid /users/{uid}.publicId remains blocked (Status: 403)', resP3iChangePidBlocked.statusCode, 403);

  console.log('\n======================================================');
  console.log(`FINAL EMULATOR RESULTS: ${passed} PASSED, ${failed} FAILED (TOTAL: ${passed + failed})`);
  console.log('======================================================');

  if (failed > 0) {
    process.exit(1);
  }
}

run().catch(err => {
  console.error('Fatal error during emulator test execution:', err);
  process.exit(1);
});
