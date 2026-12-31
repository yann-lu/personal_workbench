<script setup lang="ts">
import StewardConversation from './StewardConversation.vue'
</script>

<template>
  <div class="h-full overflow-y-auto bg-[var(--bg-app)]">
    <div class="st-page-wrap anim-view">
      <section class="st-page-frame">
        <StewardConversation context="page" />
      </section>
    </div>
  </div>
</template>

<style scoped>
.st-page-wrap {
  width: 100%;
  max-width: 1080px;
  height: 100%;
  margin: 0 auto;
  padding: 24px clamp(14px, 3vw, 34px) 28px;
}
.st-page-frame {
  height: 100%;
  min-height: 520px;
  overflow: hidden;
  border: 1px solid var(--border);
  border-radius: 16px;
  background: var(--bg-surface);
  box-shadow: var(--shadow-soft);
}
@media (max-width: 640px) {
  .st-page-wrap {
    padding: 0;
    height: 100%;
  }
  .st-page-frame {
    min-height: 0;
    border: 0;
    border-radius: 0;
    box-shadow: none;
  }
}
</style>
