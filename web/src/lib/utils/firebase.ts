import { type FirebaseApp, getApps, initializeApp } from "firebase/app";
import { type Auth, connectAuthEmulator, getAuth } from "firebase/auth";
import {
  clearIndexedDbPersistence,
  connectFirestoreEmulator,
  type Firestore,
  getFirestore,
  initializeFirestore,
  persistentLocalCache,
  persistentMultipleTabManager,
  terminate,
} from "firebase/firestore";
import {
  connectFunctionsEmulator,
  type Functions,
  getFunctions,
} from "firebase/functions";

// Public Firebase web config of inbox's project, which holds latr's todos; access is enforced by its Firestore rules. Replace when forking.
const firebaseConfig = {
  apiKey: "AIzaSyAh3xhf_5Z666w7XhgkRkurz_pMkzci2mM",
  authDomain: "hafa-inbox.firebaseapp.com",
  projectId: "hafa-inbox",
  storageBucket: "hafa-inbox.firebasestorage.app",
  messagingSenderId: "477521298784",
  appId: "1:477521298784:web:61ca95ff60ed21c20dca05",
};

/** latr's own OAuth web client (project `hafaio-latr`), so Google's sign-in screen names latr; safelisted in `hafa-inbox`'s Google provider. */
export const googleClientId =
  "598050986641-d588ge18d7un30o2713e0npv6gkgskn1.apps.googleusercontent.com";

const EMULATOR_HOST = "localhost";

let cachedApp: FirebaseApp | null = null;
let cachedAuth: Auth | null = null;
let cachedDb: Firestore | null = null;
let cachedFunctions: Functions | null = null;

/** Whether this is `bun dev:emulators`, run against the Firebase emulators started from the inbox repo. */
export function usesEmulators(): boolean {
  return import.meta.env.MODE === "emulators";
}

function app(): FirebaseApp {
  if (cachedApp) return cachedApp;
  cachedApp = getApps()[0] ?? initializeApp(firebaseConfig);
  return cachedApp;
}

export function auth(): Auth {
  if (cachedAuth) return cachedAuth;
  cachedAuth = getAuth(app());
  if (usesEmulators()) {
    connectAuthEmulator(cachedAuth, `http://${EMULATOR_HOST}:9099`, {
      disableWarnings: true,
    });
  }
  return cachedAuth;
}

export function db(): Firestore {
  if (cachedDb) return cachedDb;
  try {
    cachedDb = initializeFirestore(app(), {
      localCache: persistentLocalCache({
        tabManager: persistentMultipleTabManager(),
      }),
    });
    if (usesEmulators()) {
      connectFirestoreEmulator(cachedDb, EMULATOR_HOST, 8080);
    }
  } catch (e) {
    // Firestore was already initialized (e.g. HMR reusing the app instance) —
    // fall back to the existing handle so we don't crash.
    console.warn("firestore: reusing existing instance", e);
    cachedDb = getFirestore(app());
  }
  return cachedDb;
}

/** inbox's Cloud Functions, for `deleteAccount`. */
export function functions(): Functions {
  if (cachedFunctions) return cachedFunctions;
  cachedFunctions = getFunctions(app());
  if (usesEmulators()) {
    connectFunctionsEmulator(cachedFunctions, EMULATOR_HOST, 5001);
  }
  return cachedFunctions;
}

/** Ends the Firestore instance and wipes its on-device cache, unsent writes included; the next [db] call starts a fresh one. */
export async function clearDbCache(): Promise<void> {
  const ended = cachedDb;
  if (!ended) return;
  cachedDb = null;
  await terminate(ended);
  await clearIndexedDbPersistence(ended);
}

export function firebaseConfigured(): boolean {
  return firebaseConfig.appId !== "";
}
