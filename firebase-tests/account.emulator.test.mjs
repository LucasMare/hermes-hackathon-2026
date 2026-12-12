import { test } from 'node:test';
import assert from 'node:assert/strict';
import { randomUUID } from 'node:crypto';
import { initializeApp, deleteApp } from 'firebase/app';
import {
  connectAuthEmulator, createUserWithEmailAndPassword, EmailAuthProvider,
  getAuth, linkWithCredential, signInAnonymously, signInWithEmailAndPassword
} from 'firebase/auth';
import { connectFirestoreEmulator, doc, getDocFromServer, getFirestore, serverTimestamp, setDoc } from 'firebase/firestore';

test('Auth emulator linking retains UID and Firestore keeps both accounts isolated', async () => {
  assert.ok(process.env.FIREBASE_AUTH_EMULATOR_HOST, 'Run with Auth emulator');
  const app = initializeApp({ projectId: 'cliperoo-rules-test', apiKey: 'emulator-only' });
  try {
    const auth = getAuth(app);
    connectAuthEmulator(auth, `http://${process.env.FIREBASE_AUTH_EMULATOR_HOST}`, { disableWarnings: true });
    const firestore = getFirestore(app);
    connectFirestoreEmulator(firestore, '127.0.0.1', 8080);
    const email = `${randomUUID()}@example.test`;
    const password = randomUUID();
    const { user } = await signInAnonymously(auth);
    const uid = user.uid;
    const profile = doc(firestore, 'users', uid);
    const initial = { uid, name: 'Original', signature: 'moon', paper: { style: 'cream', stickers: [] },
      createdAt: serverTimestamp(), updatedAt: serverTimestamp() };
    await setDoc(profile, initial);
    const linked = await linkWithCredential(user, EmailAuthProvider.credential(email, password));
    assert.equal(linked.user.uid, uid);
    const second = await createUserWithEmailAndPassword(auth, `${randomUUID()}@example.test`, randomUUID());
    assert.notEqual(second.user.uid, uid);
    await assert.rejects(getDocFromServer(profile), { code: 'permission-denied' });
    await assert.rejects(setDoc(profile, { ...initial, name: 'Denied overwrite' }), { code: 'permission-denied' });
    await assert.rejects(signInWithEmailAndPassword(auth, email, randomUUID()));
    assert.equal(auth.currentUser.uid, second.user.uid);
    await signInWithEmailAndPassword(auth, email, password);
    assert.equal(auth.currentUser.uid, uid);
    assert.equal((await getDocFromServer(profile)).data().name, 'Original');
  } finally {
    await deleteApp(app);
  }
});
