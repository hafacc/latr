<script lang="ts">
import DeleteAccount from "../../lib/components/delete-account.svelte";
import PageHead from "../../lib/components/page-head.svelte";
</script>

<PageHead
  meta={{
    path: "/delete-account/",
    title: "Delete your account · Latr",
    description:
      "Sign in and delete your Latr account and everything synced to it.",
  }}
/>

<DeleteAccount />
