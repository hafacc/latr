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
  getDocsFromServer,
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
// The account whose todos deleting it kept on this device: they stay out of it until a new sign-in.
const KEPT_FROM_KEY = "latr:kept-from:v1";
// Held by the one tab moving this device's todos into the account.
const MOVE_LOCK = "latr:move";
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

/** An account's todos and snooze counts, to keep on the device once it is deleted. */
type AccountCopy = {
  uid: string;
  todos: Todo[];
  counts: DevicePartition;
};

function askToStay(event: BeforeUnloadEvent): void {
  event.preventDefault();
}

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
  // Nothing moves into the account while either is true.
  private leaving = false;
  private deleting = false;
  private moving: { done: Promise<void>; stop: AbortController } | null = null;
  // What a failed delete meant to keep, only in memory: the server may have deleted the account all the same.
  private kept: AccountCopy | null = null;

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
        if (u && u.uid !== prevUid) {
          this.swapToFirestore(u.uid);
          this.finishMove();
        }
        // Also how a sign-out made in another tab reaches this one.
        else if (!u && prevUid !== null) {
          if (!this.leaving) this.keepHeldCopy();
          void this.leaveAccount();
        }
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

  /** Whether a delete of the account is running, during which it can't be signed out of or deleted again. */
  isDeletingAccount(): boolean {
    return this.deleting;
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
    this.refuseWhileDeleting();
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
    this.setKeptFrom(null);
    this.leaving = false;
    const { uid } = (await signInWithCredential(auth(), credential)).user;
    await this.moveIntoAccount(uid);
  }

  /**
   * Sign out and wipe the account's data from this device. Returns "pending",
   * changing nothing, when edits haven't reached the account within a short
   * wait; [force] signs out anyway and drops them.
   */
  async signOut(force = false): Promise<"done" | "pending"> {
    this.refuseWhileDeleting();
    this.leaving = true;
    try {
      if (this.firestoreStore && !force && !(await this.writesSent())) {
        return "pending";
      } else {
        await auth().signOut();
        this.kept = null;
        await this.leaveAccount();
        return "done";
      }
    } finally {
      this.leaving = false;
      this.finishMove();
    }
  }

  /** Delete the whole account, inbox's mail data included, through inbox's `deleteAccount`, then sign out. [keep] first moves the todos and snooze counts back onto this device. */
  async deleteAccount(keep: boolean): Promise<void> {
    if (!this.user) return;
    this.refuseWhileDeleting();
    if (this.leaving) throw new Error("signing out");
    const { uid } = this.user;
    this.setDeleting(true);
    // The copy to keep is only in memory until the server answers.
    if (keep) globalThis.window?.addEventListener("beforeunload", askToStay);
    try {
      await this.deleteAccountOf(uid, keep);
    } finally {
      globalThis.window?.removeEventListener("beforeunload", askToStay);
      this.setDeleting(false);
      if (this.user === null) this.keepHeldCopy();
    }
  }

  /** Puts a failed delete's copy on the device when the user is gone without signing out: the delete may have finished, its answer lost. */
  private keepHeldCopy(): void {
    if (this.kept === null || this.deleting) return;
    const copy = this.kept;
    this.kept = null;
    void this.keepOnDevice(copy);
  }

  private refuseWhileDeleting(): void {
    if (this.deleting) throw new Error("the account is being deleted");
  }

  private setDeleting(deleting: boolean): void {
    this.deleting = deleting;
    this.emit();
  }

  private async deleteAccountOf(uid: string, keep: boolean): Promise<void> {
    // Read before the delete but written only after it, so a failed delete leaves nothing of the account on the device.
    const copy = keep ? await this.copyAccount(uid) : null;
    if (copy) this.kept = copy;
    await httpsCallable(functions(), "deleteAccount", {
      timeout: DELETE_TIMEOUT_MS,
    })();
    if (copy) await this.keepOnDevice(copy);
    else this.localStore.clear();
    this.kept = null;
    await auth().signOut();
    await this.leaveAccount();
  }

  /** The account's todos and snooze counts, with those of an earlier failed delete it no longer has. */
  private async copyAccount(uid: string): Promise<AccountCopy> {
    if (!this.firestoreStore) throw new Error("no account todos to keep");
    const earlier = this.kept?.uid === uid ? this.kept : null;
    const counts = this.snoozeStats.getShared();
    return {
      uid,
      todos: todosToKeep(
        earlier?.todos ?? [],
        await this.firestoreStore.readAccount(),
      ),
      counts: earlier && isEmptyPartition(counts) ? earlier.counts : counts,
    };
  }

  private async keepOnDevice({
    uid,
    todos,
    counts,
  }: AccountCopy): Promise<void> {
    this.setKeptFrom(uid);
    await this.localStore.apply(todos, []);
    this.snoozeStats.keepLocally(counts);
  }

  /** Reattach the Firestore snapshot listener (after tab wake / online), and finish a move cut short. */
  reattach(): void {
    this.finishMove();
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
    this.moving?.stop.abort();
    this.moving = null;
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

  private setKeptFrom(uid: string | null): void {
    try {
      if (uid === null) localStorage.removeItem(KEPT_FROM_KEY);
      else localStorage.setItem(KEPT_FROM_KEY, uid);
    } catch {
      // best-effort
    }
  }

  private keptFrom(): string | null {
    try {
      return localStorage.getItem(KEPT_FROM_KEY);
    } catch {
      return null;
    }
  }

  /** Moves todos still on the device while signed in, left by a sign-in that was cut short. */
  private finishMove(): void {
    if (this.user === null || this.leaving || this.deleting) return;
    if (this.keptFrom() === this.user.uid) return;
    if (this.localStore.getWithTombstones().length === 0) return;
    this.moveIntoAccount(this.user.uid).catch((e) =>
      console.error("moving this device's todos failed", e),
    );
  }

  /** Moves this device's todos and snooze counts into the account, one tab at a time. */
  private moveIntoAccount(uid: string): Promise<void> {
    if (this.moving) return this.moving.done;
    const stop = new AbortController();
    const mayForget = () => !stop.signal.aborted && this.keptFrom() !== uid;
    const mayMove = () => mayForget() && !this.leaving && !this.deleting;
    const moving = {
      stop,
      done: this.moveLocked(uid, mayMove, mayForget, stop.signal).finally(
        () => {
          if (this.moving === moving) this.moving = null;
        },
      ),
    };
    this.moving = moving;
    return moving.done;
  }

  private async moveLocked(
    uid: string,
    mayMove: () => boolean,
    mayForget: () => boolean,
    stopped: AbortSignal,
  ): Promise<void> {
    // Writes waiting on a Firestore instance that has ended never settle, which would hold the lock for good.
    const left = new Promise<void>((resolve) =>
      stopped.addEventListener("abort", () => resolve()),
    );
    const move = async () => {
      try {
        await Promise.race([
          this.mergeLocalIntoFirestore(uid, mayMove, mayForget),
          left,
        ]);
      } finally {
        // Runs even if the todo merge failed: the user is still signed in.
        try {
          if (mayMove()) {
            await Promise.race([this.snoozeStats.pushToRemote(uid), left]);
          }
        } catch (e) {
          console.error("snooze-stats sign-in push failed", e);
        }
      }
    };
    const locks = globalThis.navigator?.locks;
    if (locks) await locks.request(MOVE_LOCK, move);
    else await move();
  }

  /** Moves the saved todos and pending deletes into the account, repeating for any another tab saves meanwhile; see [planMerge]. */
  private async mergeLocalIntoFirestore(
    uid: string,
    mayMove: () => boolean,
    mayForget: () => boolean,
  ): Promise<void> {
    const col = collection(db(), "users", uid, "todos");
    const pushedIds = new Set<string>();
    let local = this.localStore.getWithTombstones();
    while (local.length > 0 && mayMove()) {
      // Unfiltered, unlike the live listener: the plan needs to see the tombstones. Never from the cache, which may be old.
      const remoteSnap = await getDocsFromServer(col);
      if (!mayMove()) return;
      const remoteById = new Map<string, Todo>(
        todosFromDocs(remoteSnap.docs).map((todo) => [todo.id, todo]),
      );
      const planned = new Set(planMerge(local, remoteById).toPush);
      // Typing leaves modifiedAt alone, so a row changed since its push can look no newer.
      const toPush = local.filter(
        (todo) => planned.has(todo) || pushedIds.has(todo.id),
      );
      for (const todo of toPush) pushedIds.add(todo.id);
      await mergeDocs(
        toPush.map((todo) => ({
          ref: doc(col, todo.id),
          fields: toFirestoreFields(todo),
        })),
      );
      // Even while signing out: they are in the account now, and left here the next sign-in would take them.
      if (!mayForget()) return;
      this.localStore.forget(local);
      local = this.localStore.getWithTombstones();
    }
  }
}
