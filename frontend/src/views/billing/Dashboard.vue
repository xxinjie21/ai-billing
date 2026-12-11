<template>
  <div class="page">
    <div class="page-head">
      <h2>用量看板</h2>
      <p class="page-desc">只读日聚合表 ai_usage_daily，不扫描明细，查询恒定快。</p>
    </div>

    <el-card class="panel">
      <el-radio-group v-model="groupBy" @change="loadStats">
        <el-radio-button label="day">按日期</el-radio-button>
        <el-radio-button label="dept">按科室</el-radio-button>
        <el-radio-button label="feature">按功能</el-radio-button>
      </el-radio-group>

      <el-table :data="rows" border size="small" v-loading="loading" class="stats-table">
        <el-table-column :prop="dimensionProp" :label="dimensionLabel" min-width="160" />
        <el-table-column prop="calls" label="调用次数" width="120" />
        <el-table-column prop="tokens" label="Tokens" width="140" />
        <el-table-column label="成本（元）" width="160">
          <template #default="{ row }">{{ Number(row.cost ?? 0).toFixed(6) }}</template>
        </el-table-column>
      </el-table>

      <el-empty v-if="!loading && rows.length === 0" description="暂无数据：先在上报页提交用量" />
    </el-card>
  </div>
</template>

<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { http, STATS_API } from '@/utils/request'

interface StatRow {
  calls?: number
  tokens?: number
  cost?: number
  [key: string]: unknown
}

const groupBy = ref<'day' | 'dept' | 'feature'>('day')
const rows = ref<StatRow[]>([])
const loading = ref(false)

const dimensionProp = computed(() => {
  return groupBy.value === 'day' ? 'stat_date' : groupBy.value === 'dept' ? 'dept_id' : 'feature'
})

const dimensionLabel = computed(() => {
  return groupBy.value === 'day' ? '日期' : groupBy.value === 'dept' ? '科室 ID' : '功能'
})

const loadStats = async () => {
  loading.value = true
  try {
    const res = await http.get(STATS_API.USAGE, { params: { groupBy: groupBy.value } })
    const data = (res.data as { data?: StatRow[] })?.data
    rows.value = data ?? []
  } catch (e) {
    console.error('查询统计失败:', e)
    rows.value = []
  } finally {
    loading.value = false
  }
}

onMounted(loadStats)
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
.stats-table {
  margin-top: 16px;
}
</style>
