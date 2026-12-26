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
            <el-button type="primary" @click="router.push('/monitor')">返回实时监控</el-button>
          </template>
        </el-result>
      </div>
    </div>
  </section>
</template>

<script setup lang="ts">
import { useRouter } from 'vue-router'

const router = useRouter()
</script>

<style scoped>
.forbidden {
  max-width: 720px;
  margin: 24px auto;
}
</style>
