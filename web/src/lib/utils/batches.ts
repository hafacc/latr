import {
  type DocumentReference,
  serverTimestamp,
  writeBatch,
} from "firebase/firestore";
import { db } from "./firebase";

/** The most writes in one batch: Firestore's cache takes time by the square of a batch's size, freezing the page on a big one. */
export const BATCH_WRITES = 50;

/** Merges each write's fields into its doc, stamped with the server's time, {@link BATCH_WRITES} to a batch. */
export async function mergeDocs(
  writes: readonly {
    /** the doc written */
    ref: DocumentReference;
    /** its fields, all but the server's time */
    fields: Record<string, unknown>;
  }[],
): Promise<void> {
  const commits: Promise<void>[] = [];
  for (let from = 0; from < writes.length; from += BATCH_WRITES) {
    const batch = writeBatch(db());
    for (const { ref, fields } of writes.slice(from, from + BATCH_WRITES)) {
      batch.set(
        ref,
        { ...fields, serverModifiedAt: serverTimestamp() },
        { merge: true },
      );
    }
    commits.push(batch.commit());
  }
  await Promise.all(commits);
}
