const assert = require('node:assert/strict');
const { initializeApp, deleteApp } = require('firebase/app');
const { getAuth, connectAuthEmulator, createUserWithEmailAndPassword } = require('firebase/auth');
const { getFirestore, connectFirestoreEmulator, doc, setDoc, getDoc, deleteDoc, getDocs,
  collection, writeBatch, serverTimestamp } = require('firebase/firestore');
const { verifyEmail } = require('./verify-email');
const PROJECT = 'drivealert-lhordkent';
const AUTH = process.env.FIREBASE_AUTH_EMULATOR_HOST || '127.0.0.1:9099';
const FIRESTORE = process.env.FIRESTORE_EMULATOR_HOST || '127.0.0.1:8080';

describe('email verification access gate', () => {
  let app;
  afterEach(async () => {
    if (app) await deleteApp(app);
    app = undefined;
  });
  it('denies direct data access until the emailed link is completed and the token refreshed', async () => {
    app = initializeApp({ projectId: PROJECT, apiKey: 'demo-key' }, 'verification-' + Date.now());
    const auth = getAuth(app);
    connectAuthEmulator(auth, `http://${AUTH}`, { disableWarnings: true });
    const db = getFirestore(app);
    connectFirestoreEmulator(db, FIRESTORE.split(':')[0], Number(FIRESTORE.split(':')[1]));
    const { user } = await createUserWithEmailAndPassword(auth, `unverified-${Date.now()}@gmail.com`, 'Password123!');
    const profile = doc(db, 'users', user.uid);
    const data = { uid: user.uid, email: user.email, firstName: 'Pending', lastName: 'User', suffix: '3rd', accountStatus: 'ACTIVE', registeredAt: serverTimestamp() };
    const denied = error => error.code === 'permission-denied';
    await assert.rejects(setDoc(profile, data), denied);
    await assert.rejects(getDoc(profile), denied);
    await assert.rejects(getDoc(doc(db, 'connectionCodes', 'DA23456789ABCDEFGHJKLMNPQRST')), denied);
    await assert.rejects(getDoc(doc(db, 'devices', 'AABBCCDDEEFF')), denied);
    assert.equal(user.emailVerified, false);
    await verifyEmail(auth, user);
    assert.equal(user.emailVerified, true);
    await assert.rejects(setDoc(profile, { ...data, suffix: 3 }), denied);
    await setDoc(profile, data);
    const saved = (await getDoc(profile)).data();
    assert.equal(saved.uid, user.uid);
    assert.equal(saved.suffix, '3rd');
  });

  it('keeps signup drafts private and only removes them when the verified profile exists', async () => {
    const nonce = Date.now();
    const owner = initializeApp({ projectId: PROJECT, apiKey: 'demo-key' }, 'draft-owner-' + nonce);
    const stranger = initializeApp({ projectId: PROJECT, apiKey: 'demo-key' }, 'draft-stranger-' + nonce);
    const connect = client => {
      const auth = getAuth(client);
      connectAuthEmulator(auth, `http://${AUTH}`, { disableWarnings: true });
      const db = getFirestore(client);
      connectFirestoreEmulator(db, FIRESTORE.split(':')[0], Number(FIRESTORE.split(':')[1]));
      return { auth, db };
    };
    const { auth, db } = connect(owner);
    const other = connect(stranger);
    const denied = error => error.code === 'permission-denied';
    try {
      const { user } = await createUserWithEmailAndPassword(auth, `draft-${nonce}@example.test`, 'Password123!');
      const { user: outsider } = await createUserWithEmailAndPassword(other.auth, `other-${nonce}@example.test`, 'Password123!');
      const pending = doc(db, 'pendingRegistrations', user.uid);
      const otherPending = doc(other.db, 'pendingRegistrations', user.uid);
      const profile = doc(db, 'users', user.uid);
      const draft = { firstName: 'Mara', middleName: 'Luz', lastName: 'Santos', suffix: 'III', phoneNumber: '09000000000' };

      await assert.rejects(setDoc(otherPending, draft), denied);
      await assert.rejects(setDoc(pending, { ...draft, password: 'Password123!' }), denied);
      await assert.rejects(setDoc(pending, { ...draft, phoneNumber: '1234' }), denied);
      await setDoc(pending, draft);
      await assert.rejects(getDoc(pending), denied);
      await assert.rejects(setDoc(profile, { uid: user.uid, ...draft }), denied);

      await verifyEmail(other.auth, outsider);
      await assert.rejects(getDoc(otherPending), denied);
      await assert.rejects(getDocs(collection(other.db, 'pendingRegistrations')), denied);
      await verifyEmail(auth, user);
      assert.deepEqual((await getDoc(pending)).data(), draft);
      await assert.rejects(setDoc(pending, { ...draft, suffix: 'Jr.' }), denied);
      await assert.rejects(deleteDoc(pending), denied);
      await assert.rejects(setDoc(profile, { uid: user.uid, firstName: 'Mara Luz Santos', lastName: 'III' }), denied);

      const batch = writeBatch(db);
      batch.set(profile, {
        uid: user.uid, ...draft, email: user.email, userRole: 'TRUSTED_CONTACT', registeredAt: serverTimestamp(),
      });
      batch.delete(pending);
      await batch.commit();
      assert.equal((await getDoc(pending)).exists(), false);
      assert.equal((await getDoc(profile)).data().suffix, 'III');
    } finally {
      await Promise.all([deleteApp(owner), deleteApp(stranger)]);
    }
  });
});
