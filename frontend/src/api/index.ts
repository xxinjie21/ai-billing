// API 基础路径（已废弃，直接使用完整 URL）
export const API_BASE_URL = ''

// 用户相关 API（保留：登录/注册/登出/搜索患者）
export const USER_API = {
  LOGIN: '/user/login',
  REGISTER: '/user/sign',
  LOGOUT: '/user/loginout',
  SEARCH: '/user/search',
}

// AI 用量上报 API
export const USAGE_API = {
  REPORT: '/usage/report',
}

// AI 额度三段式 API
export const QUOTA_API = {
  RESERVE: '/quota/reserve',
  COMMIT: '/quota/commit',
  RELEASE: '/quota/release',
  LIST: '/quota/list',
}

// 统计 API
export const STATS_API = {
  USAGE: '/stats/usage',
}
