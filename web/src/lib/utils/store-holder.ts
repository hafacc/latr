import {
  GoogleAuthProvider,
  type OAuthCredential,
  onAuthStateChanged,
  signInWithCredential,
  type User,
} from "firebase/auth";
import {
  collection,
  doc,
  getDocs,
  waitForPendingWrites,
} from "firebase/firestore";
import { httpsCallable } from "firebase/functions";
import { mergeDocs } from "./batches";
import {
  auth,
  clearDbCache,
  db,
  firebaseConfigured,
  functions,
  usesEmulators,
} from "./firebase";
import { requestGoogleAccessToken, SignInCanceled } from "./google-identity";
import { planMerge, todosToKeep } from "./merge";
import { SnoozeStatsStore } from "./snooze-stats-store";
import { type DevicePartition, isEmptyPartition } from "./snooze-suggest";
import { type Todo, todosFromDocs, toFirestoreFields } from "./todo";
import {
  FirestoreTodoStore,
  LocalTodoStore,
  type TodoStore,
} from "./todo-store";

// Set once this build has dropped the copy older builds left on the device while signed in.
const MOVED_KEY = "latr:local-moved:v1";
const SIGN_OUT_WAIT_MS = 3_000;
// Longer than the 300 s inbox gives `deleteAccount` on the server.
const DELETE_TIMEOUT_MS = 330_000;
// The Auth emulator takes no real Google token, only an unsigned id token naming the account.
const EMULATOR_CREDENTIAL = GoogleAuthProvider.credential(
  JSON.stringify({
    sub: "emulator",
    email: "emulator@example.com",
    email_verified: true,
  }),
);

/** Owns the live [TodoStore]; swaps it at the auth boundary. Todos move into the account on [signIn] and leave the device on [signOut]; [deleteAccount] can move them back. */
export class TodoStoreHolder {
  private localStore = new LocalTodoStore();
  private firestoreStore: FirestoreTodoStore | null = null;
  private currentStore: TodoStore = this.localStore;
  readonly snoozeStats = new SnoozeStatsStore();
  private listeners = new Set<() => void>();
  private storeUnsub: (() => void) | null = null;
  private unsubAuth: (() => void) | null = null;
  private user: User | null = null;
  // Firebase asks the server about a saved sign-in before it says who is signed in.
  private userKnown = !firebaseConfigured();
  // What a failed delete meant to keep, only in memory: the server may have deleted the account all the same.
  private kept: {
    uid: string;
    todos: Todo[];
    counts: DevicePartition;
  } | null = null;

  constructor() {
    this.setup();
  }

  /** Idempotent; re-run after [dispose] to survive a StrictMode double-mount. */
  setup(): void {
    this.wireStoreListener();
    if (!this.unsubAuth && firebaseConfigured()) {
      this.unsubAuth = onAuthStateChanged(auth(), (u) => {
        const prevUid = this.user?.uid ?? null;
        this.user = u;
        this.dropStaleLocalCopy(u !== null);
        if (u && u.uid !== prevUid) this.swapToFirestore(u.uid);
        // Also how a sign-out made in another tab reaches this one.
        else if (!u && prevUid !== null) void this.leaveAccount();
        this.userKnown = true;
        this.emit();
      });
    }
  }

  getStore(): TodoStore {
    return this.currentStore;
  }

  /** Whether the todos to show are known: whose they are, and that they have been read. */
  isLoaded(): boolean {
    return this.userKnown && this.currentStore.isLoaded();
  }

  getUser(): User | null {
    return this.user;
  }

  /** Subscribe to changes to the active store's todos AND to store swaps. */
  subscribe(listener: () => void): () => void {
    this.listeners.add(listener);
    return () => {
      this.listeners.delete(listener);
    };
  }

  hydrate(): void {
    this.localStore.hydrate();
    this.snoozeStats.hydrate();
  }

  /** Sign in with Google through Firebase Auth, then push offline local edits into Firestore. */
  async signIn(): Promise<void> {
    if (!firebaseConfigured()) {
      throw new Error("firebase not configured");
    }
    let credential: OAuthCredential;
    try {
      credential = usesEmulators()
        ? EMULATOR_CREDENTIAL
        : GoogleAuthProvider.credential(null, await requestGoogleAccessToken());
    } catch (e) {
      // A dismissed popup is benign; real failures propagate.
      if (e instanceof SignInCanceled) return;
      throw e;
    }
    const { uid } = (await signInWithCredential(auth(), credential)).user;
    try {
      await this.mergeLocalIntoFirestore(uid);
    } finally {
      // Runs even if the todo merge failed: the user is still signed in.
      try {
        await this.snoozeStats.pushToRemote(uid);
      } catch (e) {
        console.error("snooze-stats sign-in push failed", e);
      }
    }
  }

  /**
   * Sign out and wipe the account's data from this device. Returns "pending",
   * changing nothing, when edits haven't reached the account within a short
   * wait; [force] signs out anyway and drops them.
   */
  async signOut(force = false): Promise<"done" | "pending"> {
    if (this.firestoreStore && !force && !(await this.writesSent())) {
      return "pending";
    } else {
      await auth().signOut();
      await this.leaveAccount();
      return "done";
    }
  }

  /** Delete the whole account, inbox's mail data included, through inbox's `deleteAccount`, then sign out. [keep] first moves the todos and snooze counts back onto this device. */
  async deleteAccount(keep: boolean): Promise<void> {
    if (!this.user) return;
    const { uid } = this.user;
    // Read before the delete but written only after it, so a failed delete leaves nothing of the account on the device.
    if (keep) {
      if (!this.firestoreStore) throw new Error("no account todos to keep");
      const earlier = this.kept?.uid === uid ? this.kept : null;
      const counts = this.snoozeStats.getShared();
      this.kept = {
        uid,
        todos: todosToKeep(
          earlier?.todos ?? [],
          await this.firestoreStore.readAccount(),
        ),
        counts: earlier && isEmptyPartition(counts) ? earlier.counts : counts,
      };
    }
    await httpsCallable(functions(), "deleteAccount", {
      timeout: DELETE_TIMEOUT_MS,
    })();
    if (keep && this.kept) {
      this.localStore.replaceAll(this.kept.todos);
      this.snoozeStats.keepLocally(this.kept.counts);
    } else {
      this.localStore.clear();
    }
    this.kept = null;
    await auth().signOut();
    await this.leaveAccount();
  }

  /** Reattach the Firestore snapshot listener (after tab wake / online). */
  reattach(): void {
    this.firestoreStore?.reattach();
    this.snoozeStats.reattach();
  }

  dispose(): void {
    if (this.unsubAuth) {
      this.unsubAuth();
      this.unsubAuth = null;
    }
    if (this.storeUnsub) {
      this.storeUnsub();
      this.storeUnsub = null;
    }
    this.localStore.dispose();
    this.firestoreStore?.dispose();
    this.firestoreStore = null;
    this.snoozeStats.dispose();
    // Reset so a re-setup with the same uid re-swaps instead of reusing the disposed store.
    this.user = null;
    this.userKnown = !firebaseConfigured();
    this.currentStore = this.localStore;
    this.listeners.clear();
  }

  private setStore(next: TodoStore): void {
    this.currentStore = next;
    this.wireStoreListener();
    this.emit();
  }

  private wireStoreListener(): void {
    if (this.storeUnsub) this.storeUnsub();
    this.storeUnsub = this.currentStore.subscribe(() => this.emit());
  }

  private emit(): void {
    for (const l of this.listeners) l();
  }

  private swapToFirestore(uid: string): void {
    if (this.kept?.uid !== uid) this.kept = null;
    this.firestoreStore?.dispose();
    this.firestoreStore = new FirestoreTodoStore(uid);
    this.snoozeStats.attachRemote(uid);
    this.setStore(this.firestoreStore);
  }

  private swapToLocal(): void {
    this.firestoreStore?.dispose();
    this.firestoreStore = null;
    this.snoozeStats.detachRemote();
    this.setStore(this.localStore);
  }

  private async writesSent(): Promise<boolean> {
    let timer: ReturnType<typeof setTimeout> | undefined;
    const timedOut = new Promise<boolean>((resolve) => {
      timer = setTimeout(() => resolve(false), SIGN_OUT_WAIT_MS);
    });
    try {
      return await Promise.race([
        waitForPendingWrites(db()).then(() => true),
        timedOut,
      ]);
    } catch (e) {
      console.error("waiting for unsent writes failed", e);
      return false;
    } finally {
      clearTimeout(timer);
    }
  }

  // Listeners must be gone before the Firestore instance they hang off is ended.
  private async leaveAccount(): Promise<void> {
    this.user = null;
    this.kept = null;
    // Another tab may have changed the saved todos since this one read them.
    this.localStore.flush();
    this.localStore.hydrate();
    this.swapToLocal();
    try {
      await clearDbCache();
    } catch (e) {
      console.error("clearing the firestore cache failed", e);
    }
  }

  private dropStaleLocalCopy(signedIn: boolean): void {
    try {
      if (localStorage.getItem(MOVED_KEY) !== null) return;
      if (signedIn) this.localStore.clear();
      localStorage.setItem(MOVED_KEY, "1");
    } catch {
      // best-effort
    }
  }

  /** Publish local edits and pending deletes; see [planMerge]. */
  private async mergeLocalIntoFirestore(uid: string): Promise<void> {
    const col = collection(db(), "users", uid, "todos");
    const local = this.localStore.getWithTombstones();
    // Unfiltered, unlike the live listener: the plan needs to see the tombstones.
    const remoteSnap = await getDocs(col);
    const remoteById = new Map<string, Todo>(
      todosFromDocs(remoteSnap.docs).map((todo) => [todo.id, todo]),
    );
    const { toPush } = planMerge(local, remoteById);
    await mergeDocs(
      toPush.map((todo) => ({
        ref: doc(col, todo.id),
        fields: toFirestoreFields(todo),
      })),
    );
    this.localStore.clear();
  }
}
