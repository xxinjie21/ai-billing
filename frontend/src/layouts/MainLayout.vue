<template>
  <div class="main-layout">
    <el-container>
      <el-header>
        <div class="header-content">
          <div class="logo">
            <el-icon :size="28" color="#667eea"><FirstAidKit /></el-icon>
            <span>ai-billing</span>
          </div>

          <div class="header-right">
            <div class="user-info" v-if="userInfo">
              <el-tag :type="getRoleType(userInfo.role)" size="small">
                {{ getRoleName(userInfo.role) }}
              </el-tag>
              <span class="username">{{ userInfo.name }}</span>
            </div>

            <el-dropdown @command="handleCommand">
              <el-avatar :size="40" icon="User" />
              <template #dropdown>
                <el-dropdown-menu>
                  <el-dropdown-item command="logout">退出登录</el-dropdown-item>
                </el-dropdown-menu>
              </template>
            </el-dropdown>
          </div>
        </div>
      </el-header>

      <el-container>
        <el-aside :width="asideWidth">
          <el-menu
            :default-active="activeMenu"
            background-color="#2f4639"
            text-color="rgba(255, 255, 255, 0.65)"
            active-text-color="#fff"
            :collapse="isCollapse"
            router
          >
            <template v-for="item in menuItems" :key="item.path">
              <el-menu-item v-if="!item.children" :index="item.path">
                <el-icon><component :is="item.icon" /></el-icon>
                <template #title>{{ item.title }}</template>
              </el-menu-item>
            </template>
          </el-menu>
        </el-aside>

        <el-main>
          <div class="main-content">
            <router-view />
          </div>
        </el-main>
      </el-container>
    </el-container>
  </div>
</template>

<script setup lang="ts">
import { ref, computed, onMounted, onUnmounted } from 'vue'
import { useRouter, useRoute } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { useUserStore } from '@/stores/user'
import { http, USER_API } from '@/utils/request'

const router = useRouter()
const route = useRoute()
const userStore = useUserStore()

const userInfo = computed(() => userStore.getUserInfo())
const isCollapse = ref(false)
const asideWidth = computed(() => (isCollapse.value ? '64px' : '200px'))
const activeMenu = computed(() => route.path)

interface MenuItem {
  path: string
  title: string
  icon: string
  children?: MenuItem[]
}

// 导航菜单：首页 + AI 成本治理三页
const menuItems = computed<MenuItem[]>(() => [
  { path: '/home', title: '首页', icon: 'HomeFilled' },
  { path: '/billing/usage', title: '用量上报', icon: 'Upload' },
  { path: '/billing/quota', title: '额度管理', icon: 'Wallet' },
  { path: '/billing/dashboard', title: '用量看板', icon: 'DataAnalysis' },
])

const getRoleType = (role: number) => {
  const types: Record<number, 'success' | 'warning' | 'danger' | 'primary'> = {
    1: 'success',
    2: 'warning',
    3: 'danger',
    4: 'primary',
  }
  return types[role] || 'info'
}

const getRoleName = (role: number) => {
  const names: Record<number, string> = {
    1: '患者',
    2: '医院',
    3: '医保局',
    4: '管理员',
  }
  return names[role] || '未知'
}

const handleCommand = async (command: string) => {
  if (command === 'logout') {
    try {
      await ElMessageBox.confirm('确定要退出登录吗？', '提示', {
        confirmButtonText: '确定',
        cancelButtonText: '取消',
        type: 'warning',
      })

      const token = userStore.getToken()
      if (token) {
        await http.post(USER_API.LOGOUT)
      }

      userStore.logout()
      router.push('/login')
      ElMessage.success('已退出登录')
    } catch (error: any) {
      if (error !== 'cancel') {
        console.error('退出失败:', error)
      }
    }
  }
}

const handleResize = () => {
  isCollapse.value = window.innerWidth < 1200
}

onMounted(() => {
  window.addEventListener('resize', handleResize)
  handleResize()
})

onUnmounted(() => {
  window.removeEventListener('resize', handleResize)
})
</script>

<style lang="scss" scoped>
.main-layout {
  height: 100vh;
  overflow: hidden;
}

.el-container {
  height: 100%;
}

.el-header {
  background: #fff;
  border-bottom: 1px solid #e8e8e8;
  padding: 0;
  display: flex;
  align-items: center;

  .header-content {
    width: 100%;
    padding: 0 24px;
    display: flex;
    justify-content: space-between;
    align-items: center;
  }

  .logo {
    display: flex;
    align-items: center;
    gap: 12px;
    font-size: 20px;
    font-weight: 600;
    color: #1a1a1a;
  }

  .header-right {
    display: flex;
    align-items: center;
    gap: 16px;

    .user-info {
      display: flex;
      align-items: center;
      gap: 12px;

      .username {
        font-size: 14px;
        color: #666;
      }
    }
  }
}

.el-aside {
  background: #2f4639;
  transition: width 0.3s;
  overflow-x: hidden;

  .el-menu {
    border-right: none;
  }
}

.el-main {
  background: #f0f2f5;
  padding: 24px;
  overflow-y: auto;

  .main-content {
    background: #fff;
    border-radius: 8px;
    padding: 24px;
    min-height: calc(100vh - 136px);
  }
}
</style>
