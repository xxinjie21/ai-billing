# ai-billing 前端

ai-billing 管理台前端：Vue 3 + TypeScript + Element Plus + ECharts，对接后端用量上报、额度治理与用量看板接口。

## 技术栈

- 框架：Vue 3.4、TypeScript 5.3、Vue Router 4.2、Pinia 2.1
- 构建：Vite 5、Sass
- UI / 图表：Element Plus 2.5、ECharts 5.6、Axios 1.6

## 页面与路由

| 路由 | 页面 | 说明 |
| --- | --- | --- |
| `/login` | 登录 | 公开 |
| `/register` | 注册 | 公开 |
| `/home` | 首页 | 登录后进入 |
| `/billing/usage` | 用量上报 | 表单提交单次调用明细 |
| `/billing/quota` | 额度管理 | 额度列表与预扣 / 提交 / 释放 |
| `/billing/dashboard` | 用量看板 | 统计卡、折线、饼图、柱状图 |

## 目录结构

```
frontend/
├── src/
│   ├── api/index.ts        # 接口路径常量
│   ├── layouts/            # 主布局
│   ├── router/             # 路由表与登录守卫
│   ├── stores/             # Pinia 登录态
│   ├── styles/             # 全局样式变量
│   ├── types/              # 类型定义
│   ├── utils/              # Axios 实例、格式化、图表主题
│   └── views/              # 登录 / 注册 / 首页 / billing 页面
├── index.html
├── package.json
├── tsconfig.json
└── vite.config.ts
```

## 开发与构建

```bash
npm install
npm run dev      # http://localhost:3000，/api 代理到 http://localhost:8080
npm run build    # vue-tsc + vite build，产物输出到 frontend/dist
npm run preview  # 预览生产构建
```

Axios 实例 `baseURL='/api'`，请求头附加登录 token，收到 `code=401` 时清理登录态并跳转登录页。
