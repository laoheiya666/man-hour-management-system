<script setup lang="ts">
import { onMounted } from 'vue'
import { useAuthStore } from '@/stores/auth'
import ProfileAvatarSection from '@/components/profile/ProfileAvatarSection.vue'
import ProfileDisplayNameSection from '@/components/profile/ProfileDisplayNameSection.vue'
import ProfilePasswordSection from '@/components/profile/ProfilePasswordSection.vue'

const auth = useAuthStore()

onMounted(() => {
  void auth.fetchMe()
})
</script>

<template>
  <div class="max-w-3xl">
    <div class="wh-card p-8">
      <h2 class="text-lg font-semibold text-[#0f172a] mb-6">个人资料</h2>
      <ProfileAvatarSection />
      <ProfileDisplayNameSection />
      <el-descriptions :column="1" border class="!bg-white rounded-lg overflow-hidden mt-8">
        <el-descriptions-item label="用户名">{{ auth.user?.username }}</el-descriptions-item>
        <el-descriptions-item label="角色">
          <el-tag type="primary" effect="light">{{ auth.user?.role }}</el-tag>
        </el-descriptions-item>
      </el-descriptions>
      <ProfilePasswordSection />
    </div>
  </div>
</template>
