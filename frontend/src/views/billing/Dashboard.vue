<template>
  <div class="page">
    <div class="page-head">
      <h2>用量看板</h2>
      <p class="page-desc">调用统计只读日聚合表，额度统计来自配额表，不扫描调用明细。</p>
    </div>

    <el-radio-group v-model="groupBy" @change="loadStats" class="group-switch">
      <el-radio-button label="day">按日期</el-radio-button>
      <el-radio-button label="dept">按科室</el-radio-button>
      <el-radio-button label="feature">按功能</el-radio-button>
    </el-radio-group>

    <!-- 统计卡：一眼看到规模、成本与额度水位 -->
    <el-row :gutter="16" class="stat-row">
      <el-col :span="6">
        <el-card class="stat-card" shadow="hover">
          <div class="stat-label">调用次数</div>
          <div class="stat-value">{{ summary.calls }}</div>
          <div class="stat-unit">次</div>
        </el-card>
      </el-col>
      <el-col :span="6">
        <el-card class="stat-card" shadow="hover">
          <div class="stat-label">总 Tokens</div>
          <div class="stat-value">{{ compact(summary.tokens) }}</div>
          <div class="stat-unit">tokens</div>
        </el-card>
      </el-col>
      <el-col :span="6">
        <el-card class="stat-card" shadow="hover">
          <div class="stat-label">总成本</div>
          <div class="stat-value">¥{{ summary.cost.toFixed(2) }}</div>
          <div class="stat-unit">元</div>
        </el-card>
      </el-col>
      <el-col :span="6">
        <el-card class="stat-card" shadow="hover">
          <div class="stat-label">额度使用率</div>
          <div class="stat-value">{{ quotaUsage.toFixed(1) }}%</div>
          <el-progress :percentage="Math.min(100, Math.round(quotaUsage))"
                       :color="progressColor" :show-text="false" class="quota-progress" />
        </el-card>
      </el-col>
    </el-row>

    <el-card v-loading="loading" class="panel">
      <template #header>
        <div class="panel-header">
          <span>用量趋势</span>
          <el-button size="small" @click="loadStats">刷新</el-button>
        </div>
      </template>

      <div v-show="!loading && rows.length === 0">
        <el-empty description="暂无数据：先到「用量上报」页提交一条调用">
          <el-button type="primary" @click="$router.push('/billing/usage')">去上报</el-button>
        </el-empty>
      </div>

      <el-row :gutter="16" v-show="rows.length > 0">
        <!-- 折线图：按维度看调用量/token 趋势 -->
        <el-col :span="24" class="chart-col">
          <div ref="trendRef" class="chart chart-trend"></div>
        </el-col>
        <!-- 饼图：成本按功能分布 -->
        <el-col :span="12" class="chart-col">
          <div ref="pieRef" class="chart chart-pie"></div>
        </el-col>
        <!-- 柱状图：调用量按维度分布 -->
        <el-col :span="12" class="chart-col">
          <div ref="barRef" class="chart chart-bar"></div>
        </el-col>
      </el-row>
    </el-card>
  </div>
</template>

<script setup lang="ts">
import { computed, nextTick, onBeforeUnmount, onMounted, ref } from 'vue'
import * as echarts from 'echarts/core'
import { BarChart, LineChart, PieChart } from 'echarts/charts'
import {
  GridComponent, LegendComponent, TitleComponent, TooltipComponent,
} from 'echarts/components'
import { CanvasRenderer } from 'echarts/renderers'
import { ElMessage } from 'element-plus'
import { http, QUOTA_API, STATS_API } from '@/utils/request'
import { baseLineOption, chartTheme } from '@/utils/chartTheme'

// 按需注册：只把用到的图/组件打进包，避免整包 ECharts 让首屏变慢
echarts.use([
  LineChart, BarChart, PieChart,
  GridComponent, TooltipComponent, LegendComponent, TitleComponent,
  CanvasRenderer,
])

interface StatRow {
  calls?: number
  tokens?: number
  cost?: number
  [key: string]: unknown
}
interface QuotaRow {
  total?: number
  used?: number
}

const groupBy = ref<'day' | 'dept' | 'feature'>('day')
const rows = ref<StatRow[]>([])
const quotas = ref<QuotaRow[]>([])
const loading = ref(false)

const trendRef = ref<HTMLElement | null>(null)
const pieRef = ref<HTMLElement | null>(null)
const barRef = ref<HTMLElement | null>(null)
let charts: echarts.ECharts[] = []
let resizeTimer: number | undefined

const dimensionProp = computed(() =>
  groupBy.value === 'day' ? 'stat_date' : groupBy.value === 'dept' ? 'dept_id' : 'feature')
const dimensionLabel = computed(() =>
  groupBy.value === 'day' ? '日期' : groupBy.value === 'dept' ? '科室 ID' : '功能')

const summary = computed(() => ({
  calls: rows.value.reduce((s, r) => s + Number(r.calls ?? 0), 0),
  tokens: rows.value.reduce((s, r) => s + Number(r.tokens ?? 0), 0),
  cost: rows.value.reduce((s, r) => s + Number(r.cost ?? 0), 0),
}))

const quotaUsage = computed(() => {
  const total = quotas.value.reduce((s, q) => s + Number(q.total ?? 0), 0)
  const used = quotas.value.reduce((s, q) => s + Number(q.used ?? 0), 0)
  return total > 0 ? (used / total) * 100 : 0
})

const progressColor = computed(() =>
  quotaUsage.value >= 90 ? '#a04335' : quotaUsage.value >= 70 ? '#96714f' : '#3a7d44')

const compact = (n: number) => {
  if (n >= 1_000_000) return `${(n / 1_000_000).toFixed(2)}M`
  if (n >= 1_000) return `${(n / 1_000).toFixed(1)}K`
  return String(n)
}

const disposeCharts = () => {
  charts.forEach(c => c.dispose())
  charts = []
}

// resize 防抖：窗口拖动时避免每像素都重排，减轻主线程压力
const onResize = () => {
  if (resizeTimer) window.clearTimeout(resizeTimer)
  resizeTimer = window.setTimeout(() => charts.forEach(c => c.resize()), 120)
}

const renderCharts = async () => {
  await nextTick()
  disposeCharts()
  if (!trendRef.value || !pieRef.value || !barRef.value) return

  const dimKey = dimensionProp.value
  const labels = rows.value.map(r => String(r[dimKey] ?? ''))
  const calls = rows.value.map(r => Number(r.calls ?? 0))
  const costs = rows.value.map(r => Number(r.cost ?? 0))
  const tokens = rows.value.map(r => Number(r.tokens ?? 0))

  // 1. 折线：调用次数（左轴）+ 成本（右轴），双轴对齐不同量纲
  const trend = echarts.init(trendRef.value)
  trend.setOption({
    ...baseLineOption,
    title: { text: `用量趋势（按${dimensionLabel.value}）`, left: 0, textStyle: { fontSize: 15, color: '#33322e' } },
    xAxis: { type: 'category', data: labels, boundaryGap: false, axisLine: { lineStyle: { color: chartTheme.axisLine } }, axisLabel: { color: chartTheme.axisLabel, fontSize: chartTheme.baseFontSize } },
    yAxis: [
      { type: 'value', name: '次', splitLine: { lineStyle: { color: chartTheme.splitLine } } },
      { type: 'value', name: '元', splitLine: { show: false } },
    ],
    series: [
      { name: '调用次数', type: 'line', smooth: true, showSymbol: false, areaStyle: { opacity: 0.12 }, data: calls },
      { name: '成本(元)', type: 'line', yAxisIndex: 1, smooth: true, showSymbol: false, data: costs },
    ],
  })

  // 2. 饼图：成本占比（按功能始终是最有看点的维度，固定用 feature 维度名）
  const pie = echarts.init(pieRef.value)
  pie.setOption({
    color: chartTheme.palette,
    title: { text: '成本分布', left: 0, textStyle: { fontSize: 15, color: '#33322e' } },
    tooltip: { trigger: 'item', formatter: '{b}: ¥{c} ({d}%)' },
    legend: { bottom: 0, textStyle: { color: chartTheme.axisLabel } },
    series: [{
      type: 'pie', radius: ['40%', '68%'], center: ['50%', '52%'],
      itemStyle: { borderColor: '#fff', borderWidth: 2 },
      label: { color: chartTheme.axisLabel, formatter: '{b}\n{d}%' },
      data: rows.value.map(r => ({ name: String(r[dimKey] ?? ''), value: Number(r.cost ?? 0) })),
    }],
  })

  // 3. 柱状：tokens 量按维度对比（tokens 比调用次数更能体现成本来源）
  const bar = echarts.init(barRef.value)
  bar.setOption({
    ...baseLineOption,
    title: { text: `Token 消耗（按${dimensionLabel.value}）`, left: 0, textStyle: { fontSize: 15, color: '#33322e' } },
    xAxis: { type: 'category', data: labels, axisLabel: { color: chartTheme.axisLabel, rotate: labels.length > 8 ? 30 : 0 }, axisLine: { lineStyle: { color: chartTheme.axisLine } } },
    yAxis: { type: 'value', splitLine: { lineStyle: { color: chartTheme.splitLine } } },
    series: [{ name: 'tokens', type: 'bar', barMaxWidth: 36, data: tokens, itemStyle: { color: chartTheme.palette[1], borderRadius: [3, 3, 0, 0] } }],
  })

  charts = [trend, pie, bar]
}

const loadStats = async () => {
  loading.value = true
  try {
    const [statsRes, quotaRes] = await Promise.all([
      http.get(STATS_API.USAGE, { params: { groupBy: groupBy.value } }),
      http.get(QUOTA_API.LIST),
    ])
    rows.value = (statsRes.data as { data?: StatRow[] })?.data ?? []
    quotas.value = (quotaRes.data as QuotaRow[]) ?? []
    await renderCharts()
  } catch (e) {
    console.error('查询看板失败:', e)
    ElMessage.error('加载看板数据失败，请检查后端服务')
    rows.value = []
  } finally {
    loading.value = false
  }
}

onMounted(() => {
  loadStats()
  window.addEventListener('resize', onResize)
})

onBeforeUnmount(() => {
  window.removeEventListener('resize', onResize)
  if (resizeTimer) window.clearTimeout(resizeTimer)
  disposeCharts()
})
</script>

<style scoped>
.page-head { margin-bottom: 16px; }
.page-head h2 { margin: 0 0 4px; font-size: 22px; color: #33322e; }
.page-desc { margin: 0; color: #6b6558; font-size: 13px; }
.group-switch { margin-bottom: 16px; }
.stat-row { margin-bottom: 16px; }
.stat-card { border-color: #ddd7c9; text-align: center; padding: 8px 0; }
.stat-label { color: #6b6558; font-size: 13px; }
.stat-value { color: #2f4639; font-size: 28px; font-weight: 600; margin-top: 6px; }
.stat-unit { color: #8a8578; font-size: 12px; }
.quota-progress { margin-top: 8px; }
.panel { border-color: #ddd7c9; }
.panel-header { display: flex; align-items: center; justify-content: space-between; }
.chart-col { margin-bottom: 16px; }
.chart { width: 100%; }
.chart-trend { height: 300px; }
.chart-pie { height: 280px; }
.chart-bar { height: 280px; }
</style>
