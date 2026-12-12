import test from 'node:test';
import assert from 'node:assert/strict';
import fs from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';
import {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds
} from '@firebase/rules-unit-testing';
import {
  arrayUnion,
  collection,
  doc,
  getDoc,
  getDocs,
  query,
  runTransaction,
  serverTimestamp,
  setDoc,
  Timestamp,
  updateDoc,
  deleteDoc,
  where
} from 'firebase/firestore';

const __dirname = path.dirname(fileURLToPath(import.meta.url));
const RULES_PATH = path.resolve(__dirname, '../firestore.rules');
const PROJECT_ID = 'cliperoo-rules-test';

let testEnv;

function snapshot(uid, name, signature, style = 'cream') {
  return {
    userId: uid,
    name,
    signature,
    paper: {
      style,
      stickers: [{ id: signature, x: 0.25, y: 0.35, rotation: -8 }]
    }
  };
}

function openInviteDoc(code, creatorUid, snap) {
  return {
    code,
    creatorUid,
    joinerUid: null,
    participantUids: [creatorUid],
    status: 'OPEN',
    createdAt: serverTimestamp(),
    ttlSeconds: 300,
    creatorSnapshot: snap,
    joinerSnapshot: null,
    creatorConfirmed: false,
    joinerConfirmed: false,
    completedAt: null
  };
}

test.before(async () => {
  testEnv = await initializeTestEnvironment({
    projectId: PROJECT_ID,
    firestore: {
      rules: fs.readFileSync(RULES_PATH, 'utf8'),
      host: '127.0.0.1',
      port: 8080
    }
  });
});

test.after(async () => {
  await testEnv?.cleanup();
});

test.beforeEach(async () => {
  await testEnv.clearFirestore();
});

test('unauthenticated read/write is denied across all collections', async () => {
  const unauth = testEnv.unauthenticatedContext().firestore();
  await assertFails(getDoc(doc(unauth, 'users/alice')));
  await assertFails(setDoc(doc(unauth, 'users/alice'), { uid: 'alice' }));
  await assertFails(getDoc(doc(unauth, 'clipInvitations/ABCDEFGHJKMNPQ23')));
  await assertFails(getDocs(collection(unauth, 'clipEvents')));
});

test('user profiles are strictly private and reject wellbeing fields', async () => {
  const aliceDb = testEnv.authenticatedContext('alice').firestore();
  const bobDb = testEnv.authenticatedContext('bob').firestore();

  await assertSucceeds(setDoc(doc(aliceDb, 'users/alice'), {
    uid: 'alice',
    name: 'Alice',
    signature: 'moon',
    paper: { style: 'cream', stickers: [] },
    createdAt: serverTimestamp(),
    updatedAt: serverTimestamp()
  }));

  await assertFails(getDoc(doc(bobDb, 'users/alice')));
  await assertFails(setDoc(doc(bobDb, 'users/alice'), {
    uid: 'alice',
    name: 'Hacked',
    signature: 'moon',
    paper: { style: 'cream', stickers: [] },
    createdAt: serverTimestamp(),
    updatedAt: serverTimestamp()
  }));

  const paper = snapshot('alice', 'Alice', 'moon').paper;
  paper.stickers = Array.from({ length: 8 }, () => ({ ...paper.stickers[0] }));
  await assertSucceeds(updateDoc(doc(aliceDb, 'users/alice'), {
    paper, updatedAt: serverTimestamp()
  }));

  // Reject private behavioral/wellbeing fields
  await assertFails(updateDoc(doc(aliceDb, 'users/alice'), {
    strain: 80,
    updatedAt: serverTimestamp()
  }));
});

test('full two-party CLIP succeeds atomically and keeps archive private and immutable', async () => {
  const code = 'ABCDEFGHJKMNPQ23';
  const aliceDb = testEnv.authenticatedContext('alice').firestore();
  const bobDb = testEnv.authenticatedContext('bob').firestore();
  const charlieDb = testEnv.authenticatedContext('charlie').firestore();

  const aliceSnap = snapshot('alice', 'Alice', 'moon', 'cream');
  const bobSnap = snapshot('bob', 'Bob', 'cat', 'sage');
  bobSnap.paper.stickers = Array.from({ length: 8 }, () => ({ ...bobSnap.paper.stickers[0] }));

  aliceSnap.paper.stickers = Array.from({ length: 8 }, () => ({ ...aliceSnap.paper.stickers[0] }));
  // 1. Alice creates invite
  await assertSucceeds(setDoc(doc(aliceDb, `clipInvitations/${code}`), openInviteDoc(code, 'alice', aliceSnap)));

  // The host Paper stays private until a guest claims the invitation.
  const guestRef = doc(bobDb, `clipInvitations/${code}`);
  await assertFails(getDoc(guestRef));
  await assertSucceeds(runTransaction(bobDb, async tx => {
    tx.update(guestRef, {
      joinerUid: 'bob',
      participantUids: arrayUnion('bob'),
      joinerSnapshot: bobSnap,
      status: 'JOINED'
    });
  }));
  assert.deepEqual((await getDoc(guestRef)).data().creatorSnapshot, aliceSnap);

  // Stranger Charlie cannot read joined invite or list invitations
  await assertFails(getDoc(doc(charlieDb, `clipInvitations/${code}`)));
  await assertFails(getDocs(collection(charlieDb, 'clipInvitations')));

  // 3. Alice confirms first (still JOINED, no event yet)
  await assertSucceeds(updateDoc(doc(aliceDb, `clipInvitations/${code}`), {
    creatorConfirmed: true
  }));

  // 4. Bob confirms second in atomic transaction creating clipEvents/{code}
  await assertSucceeds(runTransaction(bobDb, async (tx) => {
    const inviteRef = doc(bobDb, `clipInvitations/${code}`);
    const eventRef = doc(bobDb, `clipEvents/${code}`);
    const invite = await tx.get(inviteRef);
    assert.equal(invite.data().status, 'JOINED');
    tx.update(inviteRef, {
      joinerConfirmed: true,
      status: 'COMPLETED',
      completedAt: serverTimestamp()
    });
    tx.set(eventRef, {
      id: code,
      invitationId: code,
      participantUids: ['alice', 'bob'],
      creatorSnapshot: aliceSnap,
      joinerSnapshot: bobSnap,
      signatureIds: ['moon', 'cat'],
      createdAt: serverTimestamp()
    });
  }));

  // 5. Alice & Bob can query their archive; Charlie cannot read or query it
  const aliceArchive = await assertSucceeds(
    getDocs(query(collection(aliceDb, 'clipEvents'), where('participantUids', 'array-contains', 'alice')))
  );
  assert.equal(aliceArchive.size, 1);
  await assertFails(getDoc(doc(charlieDb, `clipEvents/${code}`)));

  // 6. Completed event is immutable and invitation cannot be replayed
  await assertFails(updateDoc(doc(aliceDb, `clipEvents/${code}`), { signatureIds: ['star'] }));
  await assertFails(deleteDoc(doc(aliceDb, `clipEvents/${code}`)));
  await assertFails(updateDoc(doc(bobDb, `clipInvitations/${code}`), { status: 'OPEN' }));
});

test('self-CLIP, third-party join, one-party completion, snapshot spoofing, and expired invites are rejected', async () => {
  const aliceDb = testEnv.authenticatedContext('alice').firestore();
  const bobDb = testEnv.authenticatedContext('bob').firestore();
  const charlieDb = testEnv.authenticatedContext('charlie').firestore();

  const code1 = 'ABCDEFGHJKMNPQ24';
  const aliceSnap = snapshot('alice', 'Alice', 'moon');
  await assertSucceeds(setDoc(doc(aliceDb, `clipInvitations/${code1}`), openInviteDoc(code1, 'alice', aliceSnap)));

  // Self-CLIP rejected
  await assertFails(updateDoc(doc(aliceDb, `clipInvitations/${code1}`), {
    joinerUid: 'alice',
    participantUids: ['alice', 'alice'],
    joinerSnapshot: aliceSnap,
    status: 'JOINED'
  }));

  // Weak/enumerable invitation ID rejected
  await assertFails(setDoc(doc(aliceDb, 'clipInvitations/123'), openInviteDoc('123', 'alice', aliceSnap)));

  // Bob joins code1
  const bobSnap = snapshot('bob', 'Bob', 'cat');
  await assertSucceeds(updateDoc(doc(bobDb, `clipInvitations/${code1}`), {
    joinerUid: 'bob',
    participantUids: ['alice', 'bob'],
    joinerSnapshot: bobSnap,
    status: 'JOINED'
  }));

  // Third participant Charlie cannot hijack joined invite
  await assertFails(updateDoc(doc(charlieDb, `clipInvitations/${code1}`), {
    joinerUid: 'charlie',
    participantUids: ['alice', 'charlie'],
    joinerSnapshot: snapshot('charlie', 'Charlie', 'star'),
    status: 'JOINED'
  }));

  // One-party completion without other party's confirmation rejected
  await assertFails(runTransaction(aliceDb, async (tx) => {
    tx.update(doc(aliceDb, `clipInvitations/${code1}`), {
      creatorConfirmed: true,
      status: 'COMPLETED',
      completedAt: serverTimestamp()
    });
    tx.set(doc(aliceDb, `clipEvents/${code1}`), {
      id: code1,
      invitationId: code1,
      participantUids: ['alice', 'bob'],
      creatorSnapshot: aliceSnap,
      joinerSnapshot: bobSnap,
      signatureIds: ['moon', 'cat'],
      createdAt: serverTimestamp()
    });
  }));

  // Alice confirms legitimately; Bob tries to spoof Alice's snapshot when completing -> rejected
  await assertSucceeds(updateDoc(doc(aliceDb, `clipInvitations/${code1}`), { creatorConfirmed: true }));
  await assertFails(runTransaction(bobDb, async (tx) => {
    tx.update(doc(bobDb, `clipInvitations/${code1}`), {
      joinerConfirmed: true,
      status: 'COMPLETED',
      completedAt: serverTimestamp()
    });
    tx.set(doc(bobDb, `clipEvents/${code1}`), {
      id: code1,
      invitationId: code1,
      participantUids: ['alice', 'bob'],
      creatorSnapshot: snapshot('alice', 'Spoofed', 'star'),
      joinerSnapshot: bobSnap,
      signatureIds: ['star', 'cat'],
      createdAt: serverTimestamp()
    });
  }));

  // Expired invite rejected
  const expiredCode = 'ABCDEFGHJKMNPQ25';
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const adminDb = ctx.firestore();
    await setDoc(doc(adminDb, `clipInvitations/${expiredCode}`), {
      ...openInviteDoc(expiredCode, 'alice', aliceSnap),
      createdAt: Timestamp.fromMillis(Date.now() - 10 * 60 * 1000),
      ttlSeconds: 300
    });
  });
  await assertFails(updateDoc(doc(bobDb, `clipInvitations/${expiredCode}`), {
    joinerUid: 'bob',
    participantUids: ['alice', 'bob'],
    joinerSnapshot: bobSnap,
    status: 'JOINED'
  }));
});

test('Android create transaction succeeds once and rejects code reuse', async () => {
  const db = testEnv.authenticatedContext('alice').firestore();
  const code = 'ABCDEFGHJKMNPQ29';
  const ref = doc(db, 'clipInvitations', code);
  await assertSucceeds(runTransaction(db, async tx => {
    tx.set(ref, openInviteDoc(code, 'alice', snapshot('alice','Alice','moon')));
  }));
  await assertFails(runTransaction(db, async tx => {
    tx.set(ref, openInviteDoc(code, "alice", snapshot("alice","Changed","cat")));
  }));
  assert.equal((await getDoc(ref)).data().creatorSnapshot.name, "Alice");
});

test('Paper stickers reject nested usage fields and allow the full catalog', async () => {
  const db = testEnv.authenticatedContext('alice').firestore();
  const code = 'ABCDEFGHJKMNPQ28';
  const ref = doc(db, 'clipInvitations', code);
  const own = snapshot('alice', 'Alice', 'moon');
  own.paper.stickers = Array.from({ length: 8 }, () => ({ ...own.paper.stickers[0] }));
  own.paper.stickers[7].strain = 80;
  await assertFails(setDoc(ref, openInviteDoc(code, 'alice', own)));
  delete own.paper.stickers[7].strain;
  await assertSucceeds(setDoc(ref, openInviteDoc(code, 'alice', own)));
});
