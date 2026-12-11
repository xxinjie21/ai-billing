// ECharts 统一主题：颜色对齐 tcm-ehr 前端的中式配色（墨绿/赭石/宣纸）。
//
// 为什么单独放一个文件：三个看板图共用同一套色板与样式，避免色值散落在各页
// 里各写一份导致漂移。后续改配色只改这里一处。

export interface ChartTheme {
  palette: string[]
  axisLine: string
  splitLine: string
  axisLabel: string
  baseFontSize: number
}

// 主色（墨绿）+ 辅色（赭石系），第三色起用墨绿的渐变明度，保持中式调性
export const chartTheme: ChartTheme = {
  palette: ['#2f4639', '#96714f', '#846440', '#3d5a4c', '#b89a6e', '#5a7a6a'],
  axisLine: '#ddd7c9',
  splitLine: '#efebe1',
  axisLabel: '#4a4438',
  baseFontSize: 13,
}

// 给折线/柱状图用的基础配置：网格、轴线、tooltip、图例统一
export const baseLineOption = {
  tooltip: {
    trigger: 'axis',
    backgroundColor: '#ffffff',
    borderColor: '#ddd7c9',
    textStyle: { color: '#33322e', fontSize: 13 },
  },
  legend: {
    textStyle: { color: '#4a4438', fontSize: 13 },
    bottom: 0,
  },
  grid: { left: 12, right: 20, top: 24, bottom: 40, containLabel: true },
  color: chartTheme.palette,
}
