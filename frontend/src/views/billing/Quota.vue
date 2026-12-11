<template>
  <div class="page">
    <div class="page-head">
      <h2>额度管理</h2>
      <p class="page-desc">按 scope + 周期查看额度；预扣使用条件 UPDATE（used + amount ≤ total），并发下不会超卖。</p>
    </div>

    <el-card class="panel">
      <el-form :inline="true" class="filter-form">
        <el-form-item label="范围类型">
          <el-select v-model="filter.scopeType" clearable placeholder="全部" style="width: 140px">
            <el-option label="科室 dept" value="dept" />
            <el-option label="用户 user" value="user" />
          </el-select>
        </el-form-item>
        <el-form-item label="周期">
          <el-input v-model="filter.period" clearable placeholder="例如 2026-12" style="width: 160px" />
        </el-form-item>
        <el-form-item>
          <el-button type="primary" @click="loadQuotas">查询</el-button>
        </el-form-item>
      </el-form>

      <el-table :data="quotas" border size="small" v-loading="loading" class="quota-table">
        <el-table-column prop="id" label="ID" width="70" />
        <el-table-column prop="scopeType" label="范围类型" width="100" />
        <el-table-column prop="scopeId" label="范围 ID" min-width="140" />
        <el-table-column prop="period" label="周期" width="120" />
        <el-table-column label="总额度" width="120">
          <template #default="{ row }">{{ money(row.total) }}</template>
        </el-table-column>
        <el-table-column label="已用" width="120">
          <template #default="{ row }">{{ money(row.used) }}</template>
        </el-table-column>
        <el-table-column label="使用率" width="160">
          <template #default="{ row }">
            <el-progress :percentage="usagePercent(row)" :color="progressColor(usagePercent(row))" />
          </template>
        </el-table-column>
        <el-table-column label="操作" width="220" fixed="right">
          <template #default="{ row }">
            <el-button size="small" type="primary" @click="openOpDialog(row, 'reserve')">预扣</el-button>
            <el-button size="small" type="success" @click="openOpDialog(row, 'commit')">提交</el-button>
            <el-button size="small" type="warning" @click="openOpDialog(row, 'release')">释放</el-button>
          </template>
        </el-table-column>
      </el-table>
    </el-card>

    <el-dialog v-model="opDialog.visible" :title="opTitle" width="440px">
      <el-form label-width="90px">
        <el-form-item label="requestId">
          <el-input v-model="opDialog.requestId" placeholder="本次操作的唯一请求 ID" />
        </el-form-item>
        <el-form-item v-if="opDialog.type === 'reserve'" label="预扣金额">
          <el-input-number v-model="opDialog.amount" :min="0.000001" :precision="6" :step="0.01" style="width: 100%" />
        </el-form-item>
        <p class="dialog-tip" v-if="opDialog.type !== 'reserve'">commit / release 会按该 requestId 的 reserve 金额执行。</p>
      </el-form>
      <template #footer>
        <el-button @click="opDialog.visible = false">取消</el-button>
        <el-button type="primary" :loading="opDialog.submitting" @click="submitOp">确定</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { http, QUOTA_API } from '@/utils/request'

interface QuotaRow {
  id: number
  scopeType: string
  scopeId: string
  period: string
  total: number
  used: number
  version: number
}

const loading = ref(false)
const quotas = ref<QuotaRow[]>([])

const filter = reactive({ scopeType: '', period: '' })

const opDialog = reactive({
  visible: false,
  type: 'reserve' as 'reserve' | 'commit' | 'release',
  requestId: '',
  amount: 0.01,
  scopeType: '',
  scopeId: '',
  period: '',
  submitting: false,
})

const opTitle = computed(() => {
  const map = { reserve: '预扣额度', commit: '提交预扣', release: '释放预扣' }
  return map[opDialog.type]
})

const money = (v: number | string | null | undefined) => {
  const n = Number(v ?? 0)
  return n.toFixed(6)
}

const usagePercent = (row: QuotaRow) => {
  const total = Number(row.total)
  if (!total) return 0
  return Math.min(100, Math.round((Number(row.used) / total) * 100))
}

const progressColor = (p: number) => (p >= 90 ? '#a04335' : p >= 70 ? '#96714f' : '#3a7d44')

const loadQuotas = async () => {
  loading.value = true
  try {
    const res = await http.get(QUOTA_API.LIST, {
      params: {
        scopeType: filter.scopeType || undefined,
        period: filter.period || undefined,
      },
    })
    quotas.value = (res.data as QuotaRow[]) ?? []
  } catch (e) {
    console.error('查询额度失败:', e)
  } finally {
    loading.value = false
  }
}

const openOpDialog = (row: QuotaRow, type: 'reserve' | 'commit' | 'release') => {
  opDialog.type = type
  opDialog.requestId = ''
  opDialog.amount = 0.01
  opDialog.scopeType = row.scopeType
  opDialog.scopeId = row.scopeId
  opDialog.period = row.period
  opDialog.visible = true
}

const submitOp = async () => {
  if (!opDialog.requestId) {
    ElMessage.warning('请填写 requestId')
    return
  }
  opDialog.submitting = true
  try {
    if (opDialog.type === 'reserve') {
      const res = await http.post(QUOTA_API.RESERVE, {
        requestId: opDialog.requestId,
        scopeType: opDialog.scopeType,
        scopeId: opDialog.scopeId,
        period: opDialog.period,
        amount: opDialog.amount,
      })
      ElMessage[res.success ? 'success' : 'warning'](res.success ? '预扣成功' : res.errorMsg || '预扣失败')
    } else {
      const url = opDialog.type === 'commit' ? QUOTA_API.COMMIT : QUOTA_API.RELEASE
      const payload: Record<string, string> = { requestId: opDialog.requestId }
      if (opDialog.type === 'release') {
        payload.scopeType = opDialog.scopeType
        payload.scopeId = opDialog.scopeId
        payload.period = opDialog.period
      }
      const res = await http.post(url, payload)
      ElMessage[res.success ? 'success' : 'warning'](res.success ? '操作成功' : res.errorMsg || '操作失败')
    }
    opDialog.visible = false
    await loadQuotas()
  } catch (e) {
    console.error('额度操作失败:', e)
  } finally {
    opDialog.submitting = false
  }
}

onMounted(loadQuotas)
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
}
.filter-form {
  margin-bottom: 8px;
}
.quota-table {
  margin-top: 8px;
}
.dialog-tip {
  color: #6b6558;
  font-size: 13px;
  margin-top: -8px;
}
</style>
