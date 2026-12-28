<template>
  <section class="page">
    <div class="panel forbidden">
      <div class="panel-body">
        <el-result
          icon="warning"
          title="无权访问"
          sub-title="当前账号没有该页面的权限码，请联系管理员分配角色。"
        >
          <template #extra>
            <div class="actions">
              <el-button @click="goBack">返回上一页</el-button>
              <el-button type="primary" @click="router.push('/monitor')">返回实时监控</el-button>
            </div>
          </template>
        </el-result>
      </div>
    </div>
  </section>
</template>

<script setup lang="ts">
import { useRouter } from 'vue-router'

const router = useRouter()

/** 直接打开 403 页时没有历史记录，退回工作台首页。 */
function goBack(): void {
  if (window.history.length > 1) {
    router.back()
    return
  }
  void router.push('/monitor')
}
</script>

<style scoped>
.forbidden {
  max-width: 720px;
  margin: 24px auto;
}

.actions {
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 12px;
}
</style>
