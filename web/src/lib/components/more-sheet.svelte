<!-- @component The phone's More sheet, as inbox's: rising from the bottom with the account and everything about the app (install, privacy, support, feedback, source, stats, the suggestions switch, sign in or out, delete account). -->
<script lang="ts">
import AccountPanel from "./account-panel.svelte";
import Sheet from "./sheet.svelte";

let {
  onClose,
}: {
  /** close it */
  onClose: () => void;
} = $props();
</script>

<Sheet label="More" {onClose}>
  <AccountPanel onDone={onClose} />
</Sheet>
