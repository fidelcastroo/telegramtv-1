const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds
} = require('@firebase/rules-unit-testing');
const { test, before, after, beforeEach } = require('node:test');
const fs = require('node:fs');

const PROJECT_ID = process.env.GCP_PROJECT || 'demo-no-project';
const [emulatorHost, emulatorPortStr] = (process.env.FIRESTORE_EMULATOR_HOST || '127.0.0.1:8085').split(':');
const emulatorPort = parseInt(emulatorPortStr, 10);

let testEnv;

before(async () => {
  testEnv = await initializeTestEnvironment({
    projectId: PROJECT_ID,
    firestore: {
      rules: fs.readFileSync('./firestore.rules', 'utf8'),
      host: emulatorHost,
      port: emulatorPort
    }
  });
});

after(async () => {
  if (testEnv) {
    await testEnv.cleanup();
  }
});

beforeEach(async () => {
  if (testEnv) {
    await testEnv.clearFirestore();
  }
});

test('Cloud Sync bundle: owner can read/write own sync doc; unauthenticated, cross-user & tampered timestamps denied', async () => {
  const aliceDb = testEnv.authenticatedContext('alice_123').firestore();
  const bobDb = testEnv.authenticatedContext('bob_456').firestore();
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  const validTs = new Date(Date.now() - 2000);

  const validPayload = {
    ownerUid: 'alice_123',
    profilesJson: '[{"id":"p1","name":"Ahmet"}]',
    progressJson: '{}',
    archiveJson: '[]',
    prefsJson: '{}',
    updatedAt: validTs
  };

  await assertFails(
    unauthDb.collection('users').doc('alice_123').collection('sync').doc('state').set(validPayload)
  );
  await assertFails(
    aliceDb.collection('users').doc('alice_123').collection('sync').doc('state').set({
      ...validPayload,
      updatedAt: new Date(Date.now() + 60000)
    })
  );
  await assertSucceeds(
    aliceDb.collection('users').doc('alice_123').collection('sync').doc('state').set(validPayload)
  );
  await assertSucceeds(
    aliceDb.collection('users').doc('alice_123').collection('sync').doc('state').get()
  );

  await assertFails(
    bobDb.collection('users').doc('alice_123').collection('sync').doc('state').get()
  );
  await assertFails(
    bobDb.collection('users').doc('alice_123').collection('sync').doc('state').set({
      ...validPayload,
      ownerUid: 'bob_456'
    })
  );
});

test('Cloud Sync sections (library, addons, telegram): owner allowed; invalid docId, oversized payload & unauthorized denied', async () => {
  const aliceDb = testEnv.authenticatedContext('alice_123').firestore();
  const bobDb = testEnv.authenticatedContext('bob_456').firestore();
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  const validTs = new Date(Date.now() - 2000);

  for (const docId of ['library', 'addons', 'telegram']) {
    const validSection = {
      ownerUid: 'alice_123',
      payloadJson: '{"items":[]}',
      updatedAt: validTs
    };

    await assertSucceeds(
      aliceDb.collection('users').doc('alice_123').collection('sync').doc(docId).set(validSection)
    );
    await assertSucceeds(
      aliceDb.collection('users').doc('alice_123').collection('sync').doc(docId).get()
    );
    await assertFails(
      bobDb.collection('users').doc('alice_123').collection('sync').doc(docId).get()
    );
    await assertFails(
      unauthDb.collection('users').doc('alice_123').collection('sync').doc(docId).set(validSection)
    );
  }

  // Unsupported docId denied
  await assertFails(
    aliceDb.collection('users').doc('alice_123').collection('sync').doc('unknown_doc').set({
      ownerUid: 'alice_123',
      payloadJson: '{}',
      updatedAt: validTs
    })
  );

  // Oversized payloadJson (> 300000 chars) denied
  await assertFails(
    aliceDb.collection('users').doc('alice_123').collection('sync').doc('addons').set({
      ownerUid: 'alice_123',
      payloadJson: 'a'.repeat(300001),
      updatedAt: validTs
    })
  );

  // Future timestamp denied
  await assertFails(
    aliceDb.collection('users').doc('alice_123').collection('sync').doc('telegram').set({
      ownerUid: 'alice_123',
      payloadJson: '{}',
      updatedAt: new Date(Date.now() + 60000)
    })
  );
});

test('Watch Party: host create, guest lookup/join by code, playback sync, chat message, and unauthorized rejections', async () => {
  const hostDb = testEnv.authenticatedContext('host_1').firestore();
  const guestDb = testEnv.authenticatedContext('guest_1').firestore();
  const strangerDb = testEnv.authenticatedContext('stranger_1').firestore();
  const unauthDb = testEnv.unauthenticatedContext().firestore();

  const created = new Date(Date.now() - 10000);
  const nowTs = new Date(Date.now() - 1000);

  const partyPayload = {
    roomCode: 'TVP123',
    hostUid: 'host_1',
    hostName: 'Ahmet',
    mediaId: 'movie_1',
    mediaTitle: 'Wind River',
    streamUrl: 'https://example.com/stream.m3u8',
    isPlaying: true,
    positionMs: 12000,
    playbackSpeed: 1.0,
    memberUids: ['host_1'],
    createdAt: created,
    updatedAt: created
  };

  await assertFails(unauthDb.collection('watch_parties').doc('TVP123').set(partyPayload));
  await assertFails(unauthDb.collection('watch_parties').doc('TVP123').get());
  await assertFails(guestDb.collection('watch_parties').doc('TVP123').set(partyPayload));

  await assertSucceeds(hostDb.collection('watch_parties').doc('TVP123').set(partyPayload));

  await assertFails(strangerDb.collection('watch_parties').get());
  await assertSucceeds(
    hostDb.collection('watch_parties').where('memberUids', 'array-contains', 'host_1').get()
  );

  await assertFails(
    strangerDb.collection('watch_parties').doc('TVP123').collection('messages').add({
      senderUid: 'stranger_1',
      senderName: 'Stranger',
      text: 'Selam',
      isReaction: false,
      createdAt: nowTs
    })
  );

  await assertSucceeds(guestDb.collection('watch_parties').doc('TVP123').get());
  await assertFails(
    guestDb.collection('watch_parties').doc('TVP123').update({
      memberUids: ['host_1', 'guest_1'],
      isPlaying: false,
      updatedAt: nowTs
    })
  );
  await assertSucceeds(
    guestDb.collection('watch_parties').doc('TVP123').update({
      memberUids: ['host_1', 'guest_1'],
      updatedAt: nowTs
    })
  );

  await assertSucceeds(
    guestDb.collection('watch_parties').doc('TVP123').collection('messages').add({
      senderUid: 'guest_1',
      senderName: 'Elif',
      text: '🔥',
      isReaction: true,
      createdAt: nowTs
    })
  );
  await assertSucceeds(
    hostDb.collection('watch_parties').doc('TVP123').collection('messages').get()
  );

  await assertSucceeds(
    hostDb.collection('watch_parties').doc('TVP123').update({
      isPlaying: false,
      positionMs: 45000,
      updatedAt: new Date(Date.now() - 500)
    })
  );
  await assertFails(
    guestDb.collection('watch_parties').doc('TVP123').update({
      isPlaying: true,
      positionMs: 99000,
      updatedAt: new Date(Date.now() - 400)
    })
  );
  await assertSucceeds(
    guestDb.collection('watch_parties').doc('TVP123').update({
      memberUids: ['host_1'],
      updatedAt: new Date(Date.now() - 300)
    })
  );
  await assertFails(
    guestDb.collection('watch_parties').doc('TVP123').collection('messages').get()
  );
  await assertFails(guestDb.collection('watch_parties').doc('TVP123').delete());
  await assertSucceeds(hostDb.collection('watch_parties').doc('TVP123').delete());
});

test('User Direct Share profile (users/{uid}): owner read/write allowed; unauthenticated, cross-user & tampered data denied', async () => {
  const aliceDb = testEnv.authenticatedContext('alice_123').firestore();
  const bobDb = testEnv.authenticatedContext('bob_456').firestore();
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  const validTs = new Date(Date.now() - 1000);

  const validProfile = {
    ownerUid: 'alice_123',
    githubToken: 'ghp_example_token_value',
    githubOwner: 'Fidelcastroo',
    repoName: 'tgtv-files',
    isRepoPrivate: true,
    lastShareAtMs: 0,
    activeLinkJson: '',
    historyJson: '[]',
    updatedAt: validTs
  };

  await assertFails(unauthDb.collection('users').doc('alice_123').set(validProfile));
  await assertFails(unauthDb.collection('users').doc('alice_123').get());
  await assertSucceeds(aliceDb.collection('users').doc('alice_123').set(validProfile));
  await assertSucceeds(aliceDb.collection('users').doc('alice_123').get());

  await assertFails(bobDb.collection('users').doc('alice_123').get());
  await assertFails(bobDb.collection('users').doc('alice_123').set({ ...validProfile, ownerUid: 'bob_456' }));
  await assertFails(aliceDb.collection('users').doc('alice_123').set({ ...validProfile, ownerUid: 'bob_456' }));
  await assertFails(aliceDb.collection('users').doc('alice_123').set({ ...validProfile, updatedAt: new Date(Date.now() + 60000) }));
  await assertFails(aliceDb.collection('users').doc('alice_123').set({ ...validProfile, githubToken: 'x'.repeat(513) }));
});

test('User Cloud Files (users/{uid}/files/{fileId}): owner read/write/delete allowed; unauthenticated, cross-user & invalid schema denied', async () => {
  const aliceDb = testEnv.authenticatedContext('alice_123').firestore();
  const bobDb = testEnv.authenticatedContext('bob_456').firestore();
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  const validTs = new Date(Date.now() - 1000);
  const nowMs = Date.now();

  const validFile = {
    ownerUid: 'alice_123',
    fileId: 'gh_1001',
    fileName: 'app-release.apk',
    safeFileName: 'app-release.apk',
    mimeType: 'application/vnd.android.package-archive',
    folderPath: '/',
    parentFolderId: 'root',
    totalSize: 15728640,
    sourceType: 'GITHUB_DIRECT',
    directUrl: 'https://github.com/Fidelcastroo/tgtv-files/releases/download/dl-20261130-120000/app-release.apk',
    releaseId: 1001,
    tagName: 'dl-20261130-120000',
    directCreatedAtMs: nowMs,
    directExpiresAtMs: nowMs + 86400000,
    updatedAt: validTs
  };

  await assertFails(unauthDb.collection('users').doc('alice_123').collection('files').doc('gh_1001').set(validFile));
  await assertFails(unauthDb.collection('users').doc('alice_123').collection('files').doc('gh_1001').get());
  await assertSucceeds(aliceDb.collection('users').doc('alice_123').collection('files').doc('gh_1001').set(validFile));
  await assertSucceeds(aliceDb.collection('users').doc('alice_123').collection('files').doc('gh_1001').get());

  await assertFails(bobDb.collection('users').doc('alice_123').collection('files').doc('gh_1001').get());
  await assertFails(bobDb.collection('users').doc('alice_123').collection('files').doc('gh_1001').delete());
  await assertFails(aliceDb.collection('users').doc('alice_123').collection('files').doc('gh_1001').set({ ...validFile, fileId: 'wrong_id' }));
  await assertFails(aliceDb.collection('users').doc('alice_123').collection('files').doc('gh_1001').set({ ...validFile, sourceType: 'UNKNOWN' }));
  await assertFails(aliceDb.collection('users').doc('alice_123').collection('files').doc('gh_1001').set({ ...validFile, updatedAt: new Date(Date.now() + 60000) }));
  await assertSucceeds(aliceDb.collection('users').doc('alice_123').collection('files').doc('gh_1001').delete());
});

test('User Stremio Addons (users/{uid}/stremio_addons/{addonId}): owner read/write/list/delete allowed; unauthenticated, cross-user & tampered schema denied', async () => {
  const aliceDb = testEnv.authenticatedContext('alice_123').firestore();
  const bobDb = testEnv.authenticatedContext('bob_456').firestore();
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  const validTs = new Date(Date.now() - 1000);

  const validAddon = {
    ownerUid: 'alice_123',
    id: 'com.linvo.cinemeta',
    manifestUrl: 'https://v3-cinemeta.strem.io/manifest.json',
    baseUrl: 'https://v3-cinemeta.strem.io',
    name: 'Cinemeta',
    version: '3.0.14',
    description: 'Official Stremio metadata addon',
    logo: 'https://v3-cinemeta.strem.io/logo.png',
    isEnabled: true,
    updatedAt: validTs
  };

  await assertFails(
    unauthDb.collection('users').doc('alice_123').collection('stremio_addons').doc('com.linvo.cinemeta').set(validAddon)
  );
  await assertFails(
    unauthDb.collection('users').doc('alice_123').collection('stremio_addons').get()
  );

  await assertSucceeds(
    aliceDb.collection('users').doc('alice_123').collection('stremio_addons').doc('com.linvo.cinemeta').set(validAddon)
  );
  await assertSucceeds(
    aliceDb.collection('users').doc('alice_123').collection('stremio_addons').doc('com.linvo.cinemeta').get()
  );
  await assertSucceeds(
    aliceDb.collection('users').doc('alice_123').collection('stremio_addons').get()
  );

  await assertFails(
    bobDb.collection('users').doc('alice_123').collection('stremio_addons').get()
  );
  await assertFails(
    bobDb.collection('users').doc('alice_123').collection('stremio_addons').doc('com.linvo.cinemeta').delete()
  );
  await assertFails(
    aliceDb.collection('users').doc('alice_123').collection('stremio_addons').doc('com.linvo.cinemeta').set({
      ...validAddon,
      id: 'mismatch_id'
    })
  );
  await assertFails(
    aliceDb.collection('users').doc('alice_123').collection('stremio_addons').doc('com.linvo.cinemeta').set({
      ...validAddon,
      updatedAt: new Date(Date.now() + 60000)
    })
  );
  await assertSucceeds(
    aliceDb.collection('users').doc('alice_123').collection('stremio_addons').doc('com.linvo.cinemeta').delete()
  );
});

