<template>
  <div class="page">
    <div class="page-head">
      <h2>用量上报</h2>
      <p class="page-desc">上报一次 AI 调用明细；同一 requestId 重复上报只计一次（唯一索引幂等）。</p>
    </div>

    <el-card class="panel">
      <el-form :model="form" label-width="110px" class="report-form">
        <el-form-item label="requestId" required>
          <el-input v-model="form.requestId" placeholder="唯一请求 ID，例如 trace-2026-12-11-0001" />
        </el-form-item>
        <el-form-item label="科室 ID" required>
          <el-input v-model="form.deptId" placeholder="例如 dept-1001" />
        </el-form-item>
        <el-form-item label="用户 ID" required>
          <el-input v-model="form.userId" placeholder="例如 user-2002" />
        </el-form-item>
        <el-form-item label="功能" required>
          <el-select v-model="form.feature" placeholder="选择功能" style="width: 100%">
            <el-option label="tcm-qc（病历质控）" value="tcm-qc" />
            <el-option label="med-qa（医疗问答）" value="med-qa" />
            <el-option label="interpret（报告解读）" value="interpret" />
          </el-select>
        </el-form-item>
        <el-form-item label="模型" required>
          <el-select v-model="form.model" placeholder="选择模型" style="width: 100%">
            <el-option label="gpt-4o" value="gpt-4o" />
            <el-option label="deepseek-chat" value="deepseek-chat" />
            <el-option label="qwen-max" value="qwen-max" />
          </el-select>
        </el-form-item>
        <el-form-item label="提示词 tokens" required>
          <el-input-number v-model="form.promptTokens" :min="0" style="width: 100%" />
        </el-form-item>
        <el-form-item label="生成 tokens" required>
          <el-input-number v-model="form.completionTokens" :min="0" style="width: 100%" />
        </el-form-item>
        <el-form-item label="成本（元）" required>
          <el-input-number v-model="form.cost" :min="0" :precision="6" :step="0.000001" style="width: 100%" />
        </el-form-item>
        <el-form-item>
          <el-button type="primary" :loading="submitting" @click="submit">上报</el-button>
          <el-button @click="resetForm">重置</el-button>
        </el-form-item>
      </el-form>
    </el-card>

    <el-card v-if="lastResult" class="panel result-panel">
      <template #header>最近一次上报结果</template>
      <el-descriptions :column="2" border size="small">
        <el-descriptions-item label="requestId">{{ lastResult.requestId }}</el-descriptions-item>
        <el-descriptions-item label="结果">
          <el-tag :type="lastResult.success ? 'success' : 'warning'" size="small">
            {{ lastResult.success ? '成功' : lastResult.message }}
          </el-tag>
        </el-descriptions-item>
      </el-descriptions>
    </el-card>
  </div>
</template>

<script setup lang="ts">
import { reactive, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { http, USAGE_API } from '@/utils/request'

const submitting = ref(false)

const form = reactive({
  requestId: '',
  deptId: '',
  userId: '',
  feature: '',
  model: '',
  promptTokens: 0,
  completionTokens: 0,
  cost: 0,
})

const lastResult = ref<{ requestId: string; success: boolean; message: string } | null>(null)

const resetForm = () => {
  form.requestId = ''
  form.deptId = ''
  form.userId = ''
  form.feature = ''
  form.model = ''
  form.promptTokens = 0
  form.completionTokens = 0
  form.cost = 0
}

const submit = async () => {
  if (!form.requestId || !form.deptId || !form.userId || !form.feature || !form.model) {
    ElMessage.warning('请填写所有必填项')
    return
  }
  submitting.value = true
  try {
    const res = await http.post(USAGE_API.REPORT, form)
    lastResult.value = {
      requestId: form.requestId,
      success: !!res.success,
      message: res.success ? '成功' : res.errorMsg || '失败',
    }
    ElMessage[res.success ? 'success' : 'warning'](res.success ? '上报成功' : res.errorMsg || '上报失败')
  } catch (e) {
    console.error('上报失败:', e)
  } finally {
    submitting.value = false
  }
}
</script>

<style scoped>
.page-head {
  margin-bottom: 16px;
}
.page-head h2 {
  margin: 0 0 4px;
  font-size: 22px;
  color: #33322e;
}
.page-desc {
  margin: 0;
  color: #6b6558;
  font-size: 13px;
}
.panel {
  border-color: #ddd7c9;
  margin-bottom: 16px;
}
.report-form {
  max-width: 640px;
}
</style>
