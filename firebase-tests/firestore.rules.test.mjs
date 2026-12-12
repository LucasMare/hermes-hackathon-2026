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
  Bytes,
  arrayUnion,
  collection,
  doc,
  getDoc,
  getDocs,
  onSnapshot,
  query,
  runTransaction,
  serverTimestamp,
  setDoc,
  Timestamp,
  updateDoc,
  deleteDoc,
  deleteField,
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

for (const protocol of ['legacy', 'V3.2 gift', 'V3.3 Paper only']) test(
  `full ${protocol} CLIP succeeds atomically and keeps archive private and immutable`, async () => {
  const modern = protocol !== 'legacy';
  const code = 'ABCDEFGHJKMNPQ23';
  const aliceDb = testEnv.authenticatedContext('alice').firestore();
  const bobDb = testEnv.authenticatedContext('bob').firestore();
  const charlieDb = testEnv.authenticatedContext('charlie').firestore();

  const aliceSnap = snapshot('alice', 'Alice', 'moon', 'cream');
  const bobSnap = snapshot('bob', 'Bob', 'cat', 'sage');
  aliceSnap.finish = 'CREASED';
  bobSnap.finish = 'RUMPLED';
  bobSnap.paper.stickers = Array.from({ length: 8 }, () => ({ ...bobSnap.paper.stickers[0] }));

  aliceSnap.paper.stickers = Array.from({ length: 8 }, () => ({ ...aliceSnap.paper.stickers[0] }));
  if (modern) {
    aliceSnap.signature = 'none';
    aliceSnap.paper.style = 'blueprint';
    aliceSnap.paper.baseColor = '#35566E';
    aliceSnap.paper.stickers[0].scale = 1.4;
    if (protocol === 'V3.2 gift') aliceSnap.gift = { kind: 'STICKER', index: 0 };
    bobSnap.signature = 'none';
    bobSnap.paper.stickers.pop();
    bobSnap.paper.photos = [{ image: Bytes.fromUint8Array(new Uint8Array(64)), x: .5, y: .5, scale: 1, rotation: 0 }];
    if (protocol === 'V3.2 gift') bobSnap.gift = { kind: 'PHOTO', index: 0 };
  }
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
  if (modern) {
    await assertFails(updateDoc(doc(aliceDb, `clipInvitations/${code}`), {
      'creatorSnapshot.gift.index': 99
    }));
  }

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
      signatureIds: [aliceSnap.signature, bobSnap.signature],
      createdAt: serverTimestamp()
    });
  }));

  // 5. Alice & Bob can query their archive; Charlie cannot read or query it
  const aliceArchive = await assertSucceeds(
    getDocs(query(collection(aliceDb, 'clipEvents'), where('participantUids', 'array-contains', 'alice')))
  );
  assert.equal(aliceArchive.size, 1);
  const bobArchive = await assertSucceeds(
    getDocs(query(collection(bobDb, 'clipEvents'), where('participantUids', 'array-contains', 'bob')))
  );
  assert.equal(bobArchive.size, 1);
  assert.deepEqual(bobArchive.docs[0].data().creatorSnapshot, aliceSnap);
  assert.deepEqual(aliceArchive.docs[0].data().joinerSnapshot, bobSnap);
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

function photos(count = 4, size = 32768) {
  return Array.from({length: count}, (_, i) => ({
    image: Bytes.fromUint8Array(new Uint8Array(size).fill(i + 1)),
    x: 0.3, y: 0.5, scale: 1.5, rotation: -12
  }));
}

test('private image data is bounded and not readable by other accounts', async () => {
  const a = testEnv.authenticatedContext('a').firestore();
  const b = testEnv.authenticatedContext('b').firestore();
  const ref = doc(a, 'users/a');
  const save = images => setDoc(ref, {
    uid: 'a', name: 'A', signature: 'photo',
    paper: {style: 'rose', stickers: [], photos: images},
    createdAt: serverTimestamp(), updatedAt: serverTimestamp()
  });
  await assertFails(save([]));
  await assertFails(save(photos(5)));
  await assertFails(save(photos(1, 32769)));
  await assertFails(save([{...photos(1)[0], image: 'file:///local.png'}]));
  await assertFails(save([{...photos(1)[0], usage: 100}]));
  await assertSucceeds(save(photos()));
  await assertFails(getDoc(doc(b, 'users/a')));
});

test('both full Papers with photo seals survive atomic exchange and reject later changes', async () => {
  const code = 'ABCDEFGHJKMNPQ29';
  const client = uid => testEnv.authenticatedContext(uid).firestore();
  const a = client('a'), b = client('b'), c = client('c');
  const snap = uid => {
    const s = snapshot(uid, uid, 'moon');
    s.signature = 'photo';
    s.paper.stickers = Array.from({length: 4}, () => ({...s.paper.stickers[0]}));
    s.paper.photos = photos();
    return s;
  };
  const host = snap('a'), guest = snap('b');
  const invite = db => doc(db, 'clipInvitations', code);
  const event = db => doc(db, 'clipEvents', code);
  await assertSucceeds(setDoc(invite(a), openInviteDoc(code, 'a', host)));
  await assertFails(getDoc(invite(c)));
  await assertSucceeds(updateDoc(invite(b), {
    joinerUid: 'b', participantUids: arrayUnion('b'), joinerSnapshot: guest, status: 'JOINED'
  }));
  await assertSucceeds(updateDoc(invite(a), {creatorConfirmed: true}));
  await assertSucceeds(runTransaction(b, async tx => {
    tx.update(invite(b), {joinerConfirmed: true, status: 'COMPLETED', completedAt: serverTimestamp()});
    tx.set(event(b), {id: code, invitationId: code, participantUids: ['a','b'],
      creatorSnapshot: host, joinerSnapshot: guest, signatureIds: ['photo','photo'], createdAt: serverTimestamp()});
  }));
  assert.deepEqual((await getDoc(event(a))).data().joinerSnapshot, guest);
  assert.deepEqual((await getDoc(event(b))).data().creatorSnapshot, host);
  await assertFails(getDoc(event(c)));
  await assertFails(updateDoc(event(a), {'creatorSnapshot.paper.photos': []}));
});

test('a started host listener sees the guest and cancellation without a manual read', async () => {
  const host = testEnv.authenticatedContext('a').firestore();
  const guest = testEnv.authenticatedContext('b').firestore();
  const code = 'ABCDEFGHJKMNPQ26';
  const ref = db => doc(db, 'clipInvitations', code);
  await setDoc(ref(host), openInviteDoc(code, 'a', snapshot('a', 'A', 'moon')));
  const seen = [];
  let unsubscribe;
  let timeout;
  try {
    await new Promise((resolve, reject) => {
      timeout = setTimeout(() => reject(new Error('Listener timed out')), 10000);
      unsubscribe = onSnapshot(ref(host), {includeMetadataChanges: true}, result => {
        if (result.metadata.hasPendingWrites || result.metadata.fromCache) return;
        const state = result.data();
        if (seen.includes(state.status)) return;
        seen.push(state.status);
        if (state.status === 'OPEN') {
          updateDoc(ref(guest), {joinerUid: 'b', participantUids: arrayUnion('b'),
            joinerSnapshot: snapshot('b', 'B', 'cat'), status: 'JOINED'}).catch(reject);
        } else if (state.status === 'JOINED') {
          if (state.joinerSnapshot.name !== 'B') return reject(new Error('Wrong Paper'));
          updateDoc(ref(guest), {status: 'CANCELLED'}).catch(reject);
        } else if (state.status === 'CANCELLED') resolve();
      }, reject);
    });
    assert.deepEqual(seen, ['OPEN', 'JOINED', 'CANCELLED']);
  } finally {
    clearTimeout(timeout);
    unsubscribe?.();
  }
});

test('visual finish is bounded, immutable, and independent of transport', async () => {
  const code = 'ABCDEFGHJKMNPQ23';
  const db = testEnv.authenticatedContext('alice').firestore();
  const ref = doc(db, 'clipInvitations', code);
  const own = snapshot('alice', 'Alice', 'moon');
  for (const extra of [{finish: 92}, {finish: 'TIRED'}, {strain: 42}, {selectedApps: []}]) {
    await assertFails(setDoc(ref, openInviteDoc(code, 'alice', {...own, ...extra})));
  }
  await assertSucceeds(setDoc(ref, openInviteDoc(code, 'alice', {...own, finish: 'FOLDED'})));
  await assertFails(updateDoc(ref, {'creatorSnapshot.finish': 'SMOOTH'}));
  const guest = doc(testEnv.authenticatedContext('bob').firestore(), 'clipInvitations', code);
  const join = {joinerUid: 'bob', joinerSnapshot: snapshot('bob', 'Bob', 'cat'),
    participantUids: arrayUnion('bob'), status: 'JOINED'};
  await assertSucceeds(updateDoc(guest, join));
  await assertFails(updateDoc(guest, join));
});

test('V3.2 rejects invalid designs, gift references and private fields', async () => {
  const db = testEnv.authenticatedContext('alice').firestore();
  const code = 'ABCDEFGHJKMNPQ23';
  const valid = snapshot('alice', 'Alice', 'moon', 'dotted');
  valid.signature = 'none';
  valid.paper.baseColor = '#C0D4B2';
  const write = snap => setDoc(doc(db, `clipInvitations/${code}`), openInviteDoc(code, 'alice', snap));
  await assertFails(write({ ...valid, paper: { ...valid.paper, baseColor: '#11223344' } }));
  await assertFails(write({ ...valid, paper: { ...valid.paper, style: 'glitter' } }));
  await assertFails(write({ ...valid, paper: { ...valid.paper, rawUsage: [] } }));
  await assertFails(write({ ...valid, gift: { kind: 'PHOTO', index: 0 } }));
  await assertFails(write({ ...valid, gift: { kind: 'STICKER', index: 1 } }));
  await assertFails(write({ ...valid, gift: { kind: 'STICKER', index: 0, image: 'unbounded' } }));
  await assertFails(write({ ...valid, signature: 'moon', gift: { kind: 'STICKER', index: 0 } }));
  await assertSucceeds(write(valid));
});


test('V4 offers can only change on the caller’s frozen Paper and invalidate prior consent', async () => {
  const code = 'ABCDEFGHJKMNPQ23';
  const alice = testEnv.authenticatedContext('alice').firestore();
  const bob = testEnv.authenticatedContext('bob').firestore();
  const stranger = testEnv.authenticatedContext('stranger').firestore();
  const ref = db => doc(db, 'clipInvitations', code);
  const event = db => doc(db, 'clipEvents', code);
  const aliceSnap = { ...snapshot('alice', 'Alice', 'star'), signature: 'none' };
  const bobSnap = { ...snapshot('bob', 'Bob', 'moon'), signature: 'none' };
  const gift = {kind: 'STICKER', index: 0};
  await assertSucceeds(setDoc(ref(alice), openInviteDoc(code, 'alice', aliceSnap)));
  await assertFails(updateDoc(ref(alice), {'creatorSnapshot.gift': gift}));
  await assertSucceeds(updateDoc(ref(bob), {
    joinerUid: 'bob', joinerSnapshot: bobSnap, participantUids: arrayUnion('bob'), status: 'JOINED'
  }));
  await assertSucceeds(updateDoc(ref(alice), {creatorConfirmed: true}));
  await assertFails(updateDoc(ref(bob), {'joinerSnapshot.gift': gift}));
  await assertFails(updateDoc(ref(bob), {'creatorSnapshot.gift': gift, creatorConfirmed: false}));
  await assertFails(updateDoc(ref(stranger), {'joinerSnapshot.gift': gift, creatorConfirmed: false}));
  await assertFails(updateDoc(ref(bob), {
    joinerSnapshot: { ...bobSnap, paper: { ...bobSnap.paper, style: 'grid' }, gift }, creatorConfirmed: false
  }));
  await assertFails(updateDoc(ref(bob), {
    'joinerSnapshot.gift': {kind: 'PHOTO', index: 0}, creatorConfirmed: false
  }));
  await assertFails(updateDoc(ref(bob), {'joinerSnapshot.gift': gift, creatorConfirmed: false, joinerConfirmed: true}));
  await assertSucceeds(updateDoc(ref(bob), {
    'joinerSnapshot.gift': gift, creatorConfirmed: false, joinerConfirmed: false
  }));
  assert.equal((await getDoc(ref(alice))).data().creatorConfirmed, false);
  await assertSucceeds(updateDoc(ref(bob), {
    'joinerSnapshot.gift': deleteField(), creatorConfirmed: false, joinerConfirmed: false
  }));
  assert.equal((await getDoc(ref(alice))).data().joinerSnapshot.gift, undefined);
  await assertSucceeds(updateDoc(ref(alice), {
    'creatorSnapshot.gift': gift, creatorConfirmed: false, joinerConfirmed: false
  }));
  await assertSucceeds(updateDoc(ref(bob), {joinerConfirmed: true}));
  async function complete(creatorSnapshot) {
    return runTransaction(alice, async tx => {
      await tx.get(ref(alice));
      tx.update(ref(alice), {creatorConfirmed: true, status: 'COMPLETED', completedAt: serverTimestamp()});
      tx.set(event(alice), {
        id: code, invitationId: code, participantUids: ['alice', 'bob'],
        creatorSnapshot, joinerSnapshot: bobSnap, signatureIds: ['none', 'none'],
        createdAt: serverTimestamp()
      });
    });
  }
  await assertFails(complete(aliceSnap));
  await assertSucceeds(complete({...aliceSnap, gift}));
  await assertFails(complete({...aliceSnap, gift}));
  await assertFails(updateDoc(ref(alice), {'creatorSnapshot.gift': deleteField(), creatorConfirmed: false, joinerConfirmed: false}));
  assert.deepEqual((await getDoc(event(bob))).data().creatorSnapshot.gift, gift);
  await assertFails(getDoc(event(stranger)));
});

test('packed Papers cap bytes, validate references and freeze two large Papers atomically', async () => {
  const code = 'ABCDEFGHJKMNPQ23';
  const alice = testEnv.authenticatedContext('alice').firestore();
  const bob = testEnv.authenticatedContext('bob').firestore();
  const stranger = testEnv.authenticatedContext('stranger').firestore();
  const create = snap => setDoc(doc(alice, 'clipInvitations', code), openInviteDoc(code, 'alice', snap));
  const assetKeys = Array.from({length: 14}, (_, i) => String.fromCharCode(97+i));
  const assetLengths = '32768'.repeat(13) + '24576';
  const assetBytes = Bytes.fromUint8Array(new Uint8Array(450560));
  const record = '050000500010000180000';
  const photoRefs = Array.from({length: 40}, (_, i) => assetKeys[i % 14]);
  const paper = {style: 'grid', baseColor: '#FFE0B6', stickers: [],
    packed: {assetKeys, assetBytes, assetLengths, photoRefs, photoPos: record.repeat(40),
      stickerRefs: Array(24).fill('star'), stickerPos: '030000800010000360000'.repeat(24)}};
  const aliceSnap = {userId: 'alice', name: 'Alice', paper, signature: 'none', gift: {kind: 'PHOTO', index: 39},
    appearance: {width: 317, height: 575, material: 'wood'}};
  const bobSnap = {userId: 'bob', name: 'Bob', paper, signature: 'none', finish: 'FOLDED',
    appearance: {width: 380, height: 745, material: 'plastic'}};
  const withPack = changes => ({...aliceSnap, paper: {...paper, packed: {...paper.packed, ...changes}}});
  await assertFails(create(withPack({photoRefs: [...photoRefs.slice(0,39), 'z']})));
  await assertFails(create(withPack({photoPos: '99999' + paper.packed.photoPos.slice(5)})));
  await assertFails(create(withPack({photoPos: paper.packed.photoPos.slice(1)})));
  await assertFails(create(withPack({assetBytes: Bytes.fromUint8Array(new Uint8Array(450561))})));
  await assertFails(create(withPack({assetBytes: 'not bytes'})));
  await assertFails(create(withPack({assetLengths: '00000'+assetLengths.slice(5)})));
  await assertFails(create(withPack({stickerRefs: Array(25).fill('star'), stickerPos: record.repeat(25)})));
  await assertFails(create({...aliceSnap, gift: {kind: 'PHOTO', index: 40}}));
  await assertSucceeds(setDoc(doc(alice, 'users', 'alice'), {
    uid: 'alice', name: 'Alice', paper, signature: 'none', createdAt: serverTimestamp(), updatedAt: serverTimestamp()
  }));
  await assertFails(getDoc(doc(stranger, 'users', 'alice')));
  await assertSucceeds(create(aliceSnap));
  const guest = doc(bob, 'clipInvitations', code);
  await assertSucceeds(updateDoc(guest, {
    joinerUid: 'bob', joinerSnapshot: bobSnap, participantUids: arrayUnion('bob'), status: 'JOINED'
  }));
  await assertSucceeds(updateDoc(doc(alice, 'clipInvitations', code), {creatorConfirmed: true}));
  await assertSucceeds(runTransaction(bob, async tx => {
    await tx.get(guest);
    tx.update(guest, {status: 'COMPLETED', joinerConfirmed: true, completedAt: serverTimestamp()});
    tx.set(doc(bob, 'clipEvents', code), {id: code, invitationId: code, participantUids: ['alice', 'bob'],
      creatorSnapshot: aliceSnap, joinerSnapshot: bobSnap, signatureIds: ['none', 'none'],
      createdAt: serverTimestamp()});
  }));
  const memory = (await assertSucceeds(getDoc(doc(alice, 'clipEvents', code)))).data();
  assert.equal(memory.creatorSnapshot.paper.packed.photoRefs.length, 40);
  assert.equal(memory.creatorSnapshot.gift.index, 39);
  assert.equal(memory.joinerSnapshot.finish, 'FOLDED');
  await assertFails(getDoc(doc(stranger, 'clipEvents', code)));
  await assertFails(updateDoc(doc(alice, 'clipEvents', code), {'creatorSnapshot.gift.index': 0}));
});

test('V4.2 binds geometry, material and expression to both original snapshots', async () => {
  const code = 'ABCDEFGHJKMNPQ23';
  const alice = testEnv.authenticatedContext('alice').firestore();
  const bob = testEnv.authenticatedContext('bob').firestore();
  const stranger = testEnv.authenticatedContext('stranger').firestore();
  const ref = db => doc(db, 'clipInvitations', code);
  const event = db => doc(db, 'clipEvents', code);
  const wood = {width: 317, height: 575, material: 'wood'};
  const plastic = {width: 380, height: 745, material: 'plastic'};
  const own = {...snapshot('alice', 'Alice', 'star'), signature: 'none', finish: 'RUMPLED', appearance: wood};
  const peer = {...snapshot('bob', 'Bob', 'moon'), signature: 'none', finish: 'FOLDED', appearance: plastic};
  for (const invalid of [{...wood, width: 551}, {...wood, height: 79}, {...wood, width: 1.5},
    {width: 317}, null, {...wood, material: 'unknown'}, {...wood, material: 2}, {...wood, strain: 86}]) {
    await assertFails(setDoc(ref(alice), openInviteDoc(code, 'alice', {...own, appearance: invalid})));
  }
  await assertSucceeds(setDoc(ref(alice), openInviteDoc(code, 'alice', own)));
  const join = {joinerUid: 'bob', joinerSnapshot: peer, participantUids: arrayUnion('bob'), status: 'JOINED'};
  await assertFails(updateDoc(ref(bob), {...join, joinerSnapshot: {...peer, appearance: {...plastic, height: 941}}}));
  await assertFails(updateDoc(ref(stranger), join));
  await assertSucceeds(updateDoc(ref(bob), join));
  await assertSucceeds(updateDoc(ref(alice), {creatorConfirmed: true}));
  await assertFails(updateDoc(ref(alice), {
    'creatorSnapshot.appearance.material': 'plastic', 'creatorSnapshot.gift': {kind: 'STICKER', index: 0},
    creatorConfirmed: false, joinerConfirmed: false
  }));
  await assertFails(updateDoc(ref(bob), {'joinerSnapshot.appearance.width': 430}));
  const complete = creatorSnapshot => runTransaction(bob, async tx => {
    await tx.get(ref(bob));
    tx.update(ref(bob), {status: 'COMPLETED', joinerConfirmed: true, completedAt: serverTimestamp()});
    tx.set(event(bob), {id: code, invitationId: code, participantUids: ['alice', 'bob'],
      creatorSnapshot, joinerSnapshot: peer, signatureIds: ['none', 'none'],
      createdAt: serverTimestamp()});
  });
  await assertFails(complete({...own, appearance: plastic}));
  await assertSucceeds(complete(own));
  const memory = (await assertSucceeds(getDoc(event(alice)))).data();
  assert.deepEqual(memory.creatorSnapshot, own);
  assert.deepEqual(memory.joinerSnapshot, peer);
  await assertFails(updateDoc(event(bob), {'joinerSnapshot.appearance.material': 'wood'}));
  await assertFails(getDoc(event(stranger)));
});

test('larger photo and symbol placements are bounded in both Paper formats', async () => {
  const db = testEnv.authenticatedContext('alice').firestore();
  const ref = doc(db, 'clipInvitations', 'ABCDEFGHJKMNPQ23');
  const bytes = Bytes.fromUint8Array(new Uint8Array(64));
  const own = snapshot('alice', 'Alice', 'star');
  const largeSticker = {...own.paper.stickers[0], scale: 2.5};
  const largePhoto = {image: bytes, x: .3, y: .5, scale: 2.5, rotation: 0};
  const legacy = {...own.paper, stickers: [largeSticker], photos: [largePhoto]};
  const record = (scale, rotation) => '0500005000' + scale + rotation;
  const packed = {style: 'cream', stickers: [], packed: {
    assetKeys: ['a'], assetLengths: '00064', assetBytes: bytes,
    photoRefs: ['a'], photoPos: record('25000', '180000'),
    stickerRefs: ['star'], stickerPos: record('25000', '360000')
  }};
  const invitation = paper => setDoc(ref, openInviteDoc(ref.id, 'alice', {...own, paper}));
  await assertFails(invitation({...legacy, stickers: [{...largeSticker, scale: 2.5001}]}));
  await assertFails(invitation({...legacy, photos: [{...largePhoto, scale: 2.5001}]}));
  await assertFails(invitation({...packed, packed: {...packed.packed, photoPos: record('25001', '180000')}}));
  await assertFails(invitation({...packed, packed: {...packed.packed, stickerPos: record('25001', '360000')}}));
  await assertSucceeds(invitation(legacy));
  const otherRef = doc(db, 'clipInvitations', 'ABCDEFGHJKMNPQ24');
  await assertSucceeds(setDoc(otherRef, openInviteDoc(otherRef.id, 'alice', {...own, paper: packed})));
});
