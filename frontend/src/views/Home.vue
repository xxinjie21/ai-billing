<template>
  <div class="home-container">
    <el-card class="welcome-card">
      <div class="welcome-content">
        <h1>欢迎使用 ai-billing</h1>
        <p class="subtitle">AI Usage &amp; Cost Governance Platform</p>

        <el-divider />

        <div class="quick-actions">
          <h3>快捷操作</h3>
          <el-space :size="16">
            <el-button type="primary" icon="Right" @click="$router.push('/login')">
              去登录
            </el-button>
          </el-space>
        </div>

        <div class="notice">
          <p>当前仅保留用户登录/注册/登出骨架。</p>
          <p>「用量」「额度」「看板」页面将在后续阶段补充。</p>
        </div>
      </div>
    </el-card>
  </div>
</template>

<script setup lang="ts">
</script>

<style lang="scss" scoped>
.home-container {
  .welcome-card {
    .welcome-content {
      padding: 40px 0;
      text-align: center;

      h1 {
        font-size: 32px;
        font-weight: 600;
        color: #1a1a1a;
        margin-bottom: 8px;
      }

      .subtitle {
        font-size: 16px;
        color: #666;
        margin-bottom: 32px;
      }

      .quick-actions {
        margin-top: 32px;

        h3 {
          font-size: 18px;
          font-weight: 600;
          color: #1a1a1a;
          margin-bottom: 16px;
        }
      }

      .notice {
        margin-top: 40px;
        padding: 20px;
        background: #f8f9fa;
        border-radius: 8px;
        color: #666;
        font-size: 14px;

        p {
          margin: 4px 0;
        }
      }
    }
  }
}
</style>
