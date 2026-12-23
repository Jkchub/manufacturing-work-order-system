<script setup>
import { onMounted, ref } from 'vue'

const username = ref('')
const password = ref('')
const user = ref(null)
const activeSection = ref('work-orders')
const errorMessage = ref('')
const submitting = ref(false)
const csrfToken = ref('')
const products = ref([])
const productForm = ref({ id: null, code: '', name: '', unit: '', enabled: true })
const productMessage = ref('')
const productError = ref('')
const savingProduct = ref(false)
const workOrders = ref({ items: [], page: 0, size: 20, totalItems: 0, totalPages: 0 })
const workOrderPage = ref(0)
const workOrderStatus = ref('')
const workOrderProductId = ref('')
const workOrderError = ref('')
const workOrderMessage = ref('')
const workOrderBusy = ref(false)
const workOrderForm = ref({ productId: '', plannedQuantity: '', requiredCompletionDate: '' })
const selectedWorkOrder = ref(null)
const selectedWorkOrderReports = ref([])
const reportForm = ref({ quantity: '' })
const reportBusy = ref(false)
const inventories = ref([])
const selectedInventory = ref(null)
const inventoryReceipts = ref([])
const inventoryError = ref('')
const dashboard = ref(null)
const dashboardError = ref('')
const dashboardLoading = ref(false)

const currentDate = new Date()
const today = `${currentDate.getFullYear()}-${String(currentDate.getMonth() + 1).padStart(2, '0')}-${String(currentDate.getDate()).padStart(2, '0')}`

const isAdmin = () => user.value?.roles.includes('ADMIN')

function progressPercentage(workOrder) {
  if (workOrder.status === 'COMPLETED') return 100
  return Math.floor((workOrder.completedQuantity / workOrder.plannedQuantity) * 100)
}

function isOverdue(workOrder) {
  return workOrder.status !== 'COMPLETED' && workOrder.requiredCompletionDate < today
}

async function readResponse(response) {
  if (!response.ok) {
    const body = await response.json().catch(() => null)
    const fallback = response.status === 401
      ? '账号或密码错误'
      : response.status === 409
        ? '当前数据状态冲突，请刷新后重试'
        : response.status === 400
          ? '请检查填写内容'
          : '请求失败，请稍后重试'
    throw new Error(body?.message || body?.detail || fallback)
  }
  return response.status === 204 ? null : response.json()
}

async function loadProducts() {
  products.value = await readResponse(await fetch('/api/admin/products', { credentials: 'include' }))
}

async function loadInventory() {
  inventories.value = await readResponse(await fetch('/api/admin/inventory', { credentials: 'include' }))
}

async function showInventory(inventory) {
  inventoryError.value = ''
  try {
    selectedInventory.value = inventory
    inventoryReceipts.value = await readResponse(await fetch(
      `/api/admin/inventory/${inventory.productId}/receipts`, { credentials: 'include' }))
  } catch (error) {
    inventoryError.value = error.message
  }
}

async function loadWorkOrders() {
  const parameters = new URLSearchParams({ page: String(workOrderPage.value), size: '20' })
  if (workOrderStatus.value) parameters.set('status', workOrderStatus.value)
  if (workOrderProductId.value) parameters.set('productId', workOrderProductId.value)
  workOrders.value = await readResponse(await fetch(`/api/work-orders?${parameters}`, { credentials: 'include' }))
}

async function loadDashboard() {
  dashboardLoading.value = true
  dashboardError.value = ''
  try {
    dashboard.value = await readResponse(await fetch('/api/work-orders/dashboard', { credentials: 'include' }))
  } catch (error) {
    dashboardError.value = error.message
  } finally {
    dashboardLoading.value = false
  }
}

async function selectSection(section) {
  activeSection.value = section
  if (section === 'dashboard') await loadDashboard()
}

async function openDashboardWorkOrder(workOrder) {
  activeSection.value = 'work-orders'
  await showWorkOrder(workOrder)
}

async function loadCurrentUser() {
  try {
    const csrfResponse = await readResponse(await fetch('/api/auth/csrf', { credentials: 'include' }))
    csrfToken.value = csrfResponse.token
    user.value = await readResponse(await fetch('/api/auth/me', { credentials: 'include' }))
    if (isAdmin()) {
      await loadProducts()
      await loadInventory()
    }
    await loadWorkOrders()
  } catch {
    user.value = null
  }
}

async function createWorkOrder() {
  workOrderBusy.value = true
  workOrderError.value = ''
  workOrderMessage.value = ''
  try {
    await readResponse(await fetch('/api/work-orders', {
      method: 'POST',
      credentials: 'include',
      headers: { 'Content-Type': 'application/json', 'X-CSRF-TOKEN': csrfToken.value },
      body: JSON.stringify({
        productId: Number(workOrderForm.value.productId),
        plannedQuantity: workOrderForm.value.plannedQuantity,
        requiredCompletionDate: workOrderForm.value.requiredCompletionDate,
      }),
    }))
    workOrderMessage.value = '工单已创建'
    workOrderForm.value = { productId: '', plannedQuantity: '', requiredCompletionDate: '' }
    workOrderPage.value = 0
    await loadWorkOrders()
    await loadDashboard()
  } catch (error) {
    workOrderError.value = error.message
  } finally {
    workOrderBusy.value = false
  }
}

async function startWorkOrder(workOrder) {
  workOrderBusy.value = true
  workOrderError.value = ''
  workOrderMessage.value = ''
  try {
    await readResponse(await fetch(`/api/work-orders/${workOrder.id}/start`, {
      method: 'POST',
      credentials: 'include',
      headers: { 'X-CSRF-TOKEN': csrfToken.value },
    }))
    workOrderMessage.value = `${workOrder.workOrderNumber} 已开始生产`
    await loadWorkOrders()
    await loadDashboard()
    if (selectedWorkOrder.value?.id === workOrder.id) {
      selectedWorkOrder.value = await readResponse(await fetch(`/api/work-orders/${workOrder.id}`, { credentials: 'include' }))
      selectedWorkOrderReports.value = await loadWorkOrderReports(workOrder.id)
    }
  } catch (error) {
    workOrderError.value = error.message
  } finally {
    workOrderBusy.value = false
  }
}

async function deleteWorkOrder(workOrder) {
  if (!window.confirm(`确定删除工单 ${workOrder.workOrderNumber} 吗？生产中的工单报工记录也会一并删除。`)) return
  workOrderBusy.value = true
  workOrderError.value = ''
  workOrderMessage.value = ''
  try {
    await readResponse(await fetch(`/api/work-orders/${workOrder.id}`, {
      method: 'DELETE',
      credentials: 'include',
      headers: { 'X-CSRF-TOKEN': csrfToken.value },
    }))
    if (selectedWorkOrder.value?.id === workOrder.id) {
      selectedWorkOrder.value = null
      selectedWorkOrderReports.value = []
    }
    workOrderPage.value = 0
    workOrderMessage.value = `${workOrder.workOrderNumber} 已删除`
    await loadWorkOrders()
    await loadDashboard()
    if (isAdmin()) await loadInventory()
  } catch (error) {
    workOrderError.value = error.message
  } finally {
    workOrderBusy.value = false
  }
}

async function showWorkOrder(workOrder) {
  workOrderError.value = ''
  try {
    selectedWorkOrder.value = await readResponse(await fetch(`/api/work-orders/${workOrder.id}`, { credentials: 'include' }))
    selectedWorkOrderReports.value = await loadWorkOrderReports(workOrder.id)
    reportForm.value = { quantity: '' }
  } catch (error) {
    workOrderError.value = error.message
  }
}

async function loadWorkOrderReports(workOrderId) {
  return readResponse(await fetch(`/api/work-orders/${workOrderId}/reports`, { credentials: 'include' }))
}

async function reportWorkOrder() {
  if (!selectedWorkOrder.value) return
  reportBusy.value = true
  workOrderError.value = ''
  workOrderMessage.value = ''
  try {
    selectedWorkOrder.value = await readResponse(await fetch(`/api/work-orders/${selectedWorkOrder.value.id}/reports`, {
      method: 'POST',
      credentials: 'include',
      headers: { 'Content-Type': 'application/json', 'X-CSRF-TOKEN': csrfToken.value },
      body: JSON.stringify({ quantity: reportForm.value.quantity }),
    }))
    selectedWorkOrderReports.value = await loadWorkOrderReports(selectedWorkOrder.value.id)
    reportForm.value = { quantity: '' }
    workOrderMessage.value = '报工已提交'
    await loadWorkOrders()
    if (isAdmin()) await loadInventory()
    await loadDashboard()
  } catch (error) {
    workOrderError.value = error.message
  } finally {
    reportBusy.value = false
  }
}

async function changeWorkOrderFilter() {
  workOrderPage.value = 0
  await loadWorkOrders()
}

async function login() {
  errorMessage.value = ''
  submitting.value = true
  try {
    user.value = await readResponse(await fetch('/api/auth/login', {
      method: 'POST',
      credentials: 'include',
      headers: {
        'Content-Type': 'application/json',
        'X-CSRF-TOKEN': csrfToken.value,
      },
      body: JSON.stringify({ username: username.value, password: password.value }),
    }))
    activeSection.value = 'work-orders'
    password.value = ''
    if (isAdmin()) {
      await loadProducts()
      await loadInventory()
    }
    await loadWorkOrders()
  } catch (error) {
    errorMessage.value = error.message
  } finally {
    submitting.value = false
  }
}

function editProduct(product) {
  productForm.value = { ...product }
  productError.value = ''
  productMessage.value = ''
}

function resetProductForm() {
  productForm.value = { id: null, code: '', name: '', unit: '', enabled: true }
  productError.value = ''
  productMessage.value = ''
}

async function saveProduct() {
  savingProduct.value = true
  productError.value = ''
  productMessage.value = ''
  const editing = productForm.value.id !== null
  const url = editing ? `/api/admin/products/${productForm.value.id}` : '/api/admin/products'
  try {
    await readResponse(await fetch(url, {
      method: editing ? 'PUT' : 'POST',
      credentials: 'include',
      headers: {
        'Content-Type': 'application/json',
        'X-CSRF-TOKEN': csrfToken.value,
      },
      body: JSON.stringify({
        code: productForm.value.code,
        name: productForm.value.name,
        unit: productForm.value.unit,
        enabled: productForm.value.enabled,
      }),
    }))
    await loadProducts()
    await loadInventory()
    productMessage.value = editing ? '产品已更新' : '产品已新增'
    resetProductForm()
  } catch (error) {
    productError.value = error.message
  } finally {
    savingProduct.value = false
  }
}

async function logout() {
  try {
    await readResponse(await fetch('/api/auth/logout', {
      method: 'POST',
      credentials: 'include',
      headers: { 'X-CSRF-TOKEN': csrfToken.value },
    }))
  } finally {
    user.value = null
    activeSection.value = 'work-orders'
  }
}

onMounted(loadCurrentUser)
</script>

<template>
  <main :class="user ? 'app-shell' : 'login-card'">
    <p class="eyebrow">制造工单管理</p>
    <header class="page-header">
      <h1>制造工单与完工入库系统</h1>
      <button v-if="user" type="button" class="secondary" @click="logout">退出登录</button>
    </header>

    <form v-if="!user" class="login-form" @submit.prevent="login">
      <label>
        账号
        <input v-model.trim="username" autocomplete="username" required>
      </label>
      <label>
        密码
        <input v-model="password" type="password" autocomplete="current-password" required>
      </label>
      <p v-if="errorMessage" class="error" role="alert">{{ errorMessage }}</p>
      <button type="submit" :disabled="submitting">
        {{ submitting ? '登录中…' : '登录' }}
      </button>
    </form>

    <div v-else class="workspace-layout">
      <aside class="sidebar">
        <div class="user-summary">
          <p>{{ user.username }} · {{ isAdmin() ? '管理员' : '生产员工' }}</p>
        </div>
        <nav class="side-navigation" aria-label="主导航">
          <button
            type="button"
            class="nav-item"
            :class="{ active: activeSection === 'dashboard' }"
            :aria-current="activeSection === 'dashboard' ? 'page' : undefined"
            @click="selectSection('dashboard')"
          >生产看板</button>
          <button
            type="button"
            class="nav-item"
            :class="{ active: activeSection === 'work-orders' }"
            :aria-current="activeSection === 'work-orders' ? 'page' : undefined"
            @click="activeSection = 'work-orders'"
          >生产工单</button>
          <button
            v-if="isAdmin()"
            type="button"
            class="nav-item"
            :class="{ active: activeSection === 'products' }"
            :aria-current="activeSection === 'products' ? 'page' : undefined"
            @click="activeSection = 'products'"
          >产品管理</button>
          <button
            v-if="isAdmin()"
            type="button"
            class="nav-item"
            :class="{ active: activeSection === 'inventory' }"
            :aria-current="activeSection === 'inventory' ? 'page' : undefined"
            @click="activeSection = 'inventory'"
          >成品库存</button>
        </nav>
      </aside>

      <section class="account-panel">
        <section v-show="activeSection === 'dashboard'" class="product-section" aria-labelledby="dashboard-heading">
          <div class="section-heading">
            <h2 id="dashboard-heading">生产看板</h2>
            <button type="button" class="secondary" :disabled="dashboardLoading" @click="loadDashboard">
              {{ dashboardLoading ? '刷新中…' : '刷新' }}
            </button>
          </div>
          <p v-if="dashboardLoading && !dashboard" class="status" role="status">正在加载看板…</p>
          <p v-if="dashboardError" class="error" role="alert">{{ dashboardError }}</p>
          <template v-if="dashboard">
            <div class="dashboard-cards">
              <article class="dashboard-card">
                <h3>待生产</h3>
                <p>{{ dashboard.pendingCount }}</p>
              </article>
              <article class="dashboard-card">
                <h3>生产中</h3>
                <p>{{ dashboard.inProgressCount }}</p>
              </article>
              <article class="dashboard-card">
                <h3>已完成</h3>
                <p>{{ dashboard.completedCount }}</p>
              </article>
              <article class="dashboard-card overdue-card">
                <h3>逾期未完成</h3>
                <p>{{ dashboard.overdueCount }}</p>
              </article>
            </div>
            <section class="dashboard-overdue" aria-labelledby="overdue-work-orders-heading">
              <div class="section-heading">
                <h3 id="overdue-work-orders-heading">逾期工单</h3>
                <span>按要求完成日期排序，最多显示 10 条</span>
              </div>
              <div class="table-wrap">
                <table>
                  <thead>
                    <tr><th>工单编号</th><th>产品</th><th>计划量</th><th>完成量</th><th>要求完成</th><th>状态</th><th>操作</th></tr>
                  </thead>
                  <tbody>
                    <tr v-for="workOrder in dashboard.overdueWorkOrders" :key="workOrder.id">
                      <td>{{ workOrder.workOrderNumber }}</td>
                      <td>{{ workOrder.productCode }} · {{ workOrder.productName }}</td>
                      <td>{{ workOrder.plannedQuantity }}</td>
                      <td>{{ workOrder.completedQuantity }}</td>
                      <td><span class="overdue-badge">{{ workOrder.requiredCompletionDate }}</span></td>
                      <td>{{ workOrder.status === 'PENDING' ? '待生产' : '生产中' }}</td>
                      <td><button type="button" class="text-button" @click="openDashboardWorkOrder(workOrder)">查看</button></td>
                    </tr>
                    <tr v-if="dashboard.overdueWorkOrders.length === 0">
                      <td colspan="7" class="empty-state">当前没有逾期工单</td>
                    </tr>
                  </tbody>
                </table>
              </div>
            </section>
          </template>
        </section>

        <section v-show="activeSection === 'products' && isAdmin()" class="product-section" aria-labelledby="products-heading">
          <div class="section-heading">
            <h2 id="products-heading">产品管理</h2>
            <button type="button" class="secondary" @click="resetProductForm">新增产品</button>
          </div>

          <p v-if="productMessage" class="success" role="status">{{ productMessage }}</p>
          <p v-if="productError" class="error" role="alert">{{ productError }}</p>

          <form class="product-form" @submit.prevent="saveProduct">
            <h3>{{ productForm.id ? '编辑产品' : '新增产品' }}</h3>
            <div class="form-grid">
              <label>
                产品编码
                <input v-model.trim="productForm.code" maxlength="64" required>
              </label>
              <label>
                产品名称
                <input v-model.trim="productForm.name" maxlength="200" required>
              </label>
              <label>
                计量单位
                <input v-model.trim="productForm.unit" maxlength="32" required>
              </label>
              <label class="checkbox-label">
                <input v-model="productForm.enabled" type="checkbox">
                启用
              </label>
            </div>
            <div class="form-actions">
              <button type="submit" :disabled="savingProduct">
                {{ savingProduct ? '保存中…' : '保存产品' }}
              </button>
              <button type="button" class="secondary" @click="resetProductForm">清空</button>
            </div>
          </form>

          <div class="table-wrap">
            <table>
              <thead>
                <tr>
                  <th>产品编码</th>
                  <th>产品名称</th>
                  <th>单位</th>
                  <th>状态</th>
                  <th>操作</th>
                </tr>
              </thead>
              <tbody>
                <tr v-for="product in products" :key="product.id">
                  <td>{{ product.code }}</td>
                  <td>{{ product.name }}</td>
                  <td>{{ product.unit }}</td>
                  <td>{{ product.enabled ? '启用' : '禁用' }}</td>
                  <td><button type="button" class="text-button" @click="editProduct(product)">编辑</button></td>
                </tr>
                <tr v-if="products.length === 0">
                  <td colspan="5" class="empty-state">暂无产品</td>
                </tr>
              </tbody>
            </table>
          </div>
        </section>

      <section v-show="activeSection === 'inventory' && isAdmin()" class="product-section" aria-labelledby="inventory-heading">
        <div class="section-heading">
          <h2 id="inventory-heading">成品库存</h2>
        </div>
        <p v-if="inventoryError" class="error" role="alert">{{ inventoryError }}</p>
        <div class="table-wrap">
          <table>
            <thead>
              <tr><th>产品编码</th><th>产品名称</th><th>单位</th><th>库存数量</th><th>操作</th></tr>
            </thead>
            <tbody>
              <tr v-for="inventory in inventories" :key="inventory.productId">
                <td>{{ inventory.productCode }}</td>
                <td>{{ inventory.productName }}</td>
                <td>{{ inventory.unit }}</td>
                <td>{{ inventory.quantity }}</td>
                <td><button type="button" class="text-button" @click="showInventory(inventory)">入库记录</button></td>
              </tr>
              <tr v-if="inventories.length === 0"><td colspan="5" class="empty-state">暂无库存产品</td></tr>
            </tbody>
          </table>
        </div>
        <article v-if="selectedInventory" class="product-form">
          <div class="section-heading">
            <h3>{{ selectedInventory.productCode }} · {{ selectedInventory.productName }} 入库记录</h3>
            <button type="button" class="secondary" @click="selectedInventory = null">关闭</button>
          </div>
          <div class="table-wrap">
            <table>
              <thead><tr><th>来源工单</th><th>数量</th><th>发生时间</th></tr></thead>
              <tbody>
                <tr v-for="receipt in inventoryReceipts" :key="receipt.id">
                  <td>{{ receipt.workOrderNumber }}</td>
                  <td>{{ receipt.quantity }}</td>
                  <td>{{ receipt.createdAt }}</td>
                </tr>
                <tr v-if="inventoryReceipts.length === 0"><td colspan="3" class="empty-state">暂无入库记录</td></tr>
              </tbody>
            </table>
          </div>
        </article>
      </section>

      <section v-show="activeSection === 'work-orders'" class="product-section" aria-labelledby="work-orders-heading">
        <div class="section-heading">
          <h2 id="work-orders-heading">生产工单</h2>
        </div>
        <p v-if="workOrderMessage" class="success" role="status">{{ workOrderMessage }}</p>
        <p v-if="workOrderError" class="error" role="alert">{{ workOrderError }}</p>

        <form v-if="isAdmin()" class="product-form" @submit.prevent="createWorkOrder">
          <h3>创建工单</h3>
          <div class="form-grid">
            <label>
              产品
              <select v-model="workOrderForm.productId" required>
                <option value="" disabled>选择启用产品</option>
                <option v-for="product in products.filter(item => item.enabled)" :key="product.id" :value="String(product.id)">
                  {{ product.code }} · {{ product.name }}
                </option>
              </select>
            </label>
            <label>
              计划数量（整数）
              <input v-model="workOrderForm.plannedQuantity" type="number" min="1" step="1" required>
            </label>
            <label>
              要求完成日期
              <input v-model="workOrderForm.requiredCompletionDate" type="date" :min="today" required>
            </label>
          </div>
          <div class="form-actions">
            <button type="submit" :disabled="workOrderBusy">{{ workOrderBusy ? '处理中…' : '创建工单' }}</button>
          </div>
        </form>

        <div class="form-grid">
          <label>
            按状态筛选
            <select v-model="workOrderStatus" @change="changeWorkOrderFilter">
              <option value="">全部状态</option>
              <option value="PENDING">待生产</option>
              <option value="IN_PROGRESS">生产中</option>
              <option value="COMPLETED">已完成</option>
            </select>
          </label>
          <label v-if="isAdmin()">
            按产品筛选
            <select v-model="workOrderProductId" @change="changeWorkOrderFilter">
              <option value="">全部产品</option>
              <option v-for="product in products" :key="product.id" :value="String(product.id)">{{ product.code }} · {{ product.name }}</option>
            </select>
          </label>
        </div>

        <div class="table-wrap">
          <table>
            <thead>
              <tr><th>工单编号</th><th>产品</th><th>计划量</th><th>完成量</th><th>进度</th><th>状态</th><th>要求完成</th><th>操作</th></tr>
            </thead>
            <tbody>
              <tr v-for="workOrder in workOrders.items" :key="workOrder.id">
                <td>{{ workOrder.workOrderNumber }}</td>
                <td>{{ workOrder.productCode }} · {{ workOrder.productName }}</td>
                <td>{{ workOrder.plannedQuantity }}</td>
                <td>{{ workOrder.completedQuantity }}</td>
                <td>
                  <div class="progress-cell">
                    <progress :value="progressPercentage(workOrder)" max="100" :aria-label="`生产进度 ${progressPercentage(workOrder)}%`"></progress>
                    <span>{{ progressPercentage(workOrder) }}%</span>
                  </div>
                </td>
                <td>{{ workOrder.status === 'PENDING' ? '待生产' : workOrder.status === 'IN_PROGRESS' ? '生产中' : '已完成' }}</td>
                <td>
                  <div class="deadline-cell">
                    <span>{{ workOrder.requiredCompletionDate }}</span>
                    <span v-if="isOverdue(workOrder)" class="overdue-badge">已逾期</span>
                  </div>
                </td>
                <td>
                  <button type="button" class="text-button" @click="showWorkOrder(workOrder)">详情</button>
                  <button v-if="!isAdmin() && workOrder.status === 'PENDING'" type="button" class="text-button" :disabled="workOrderBusy" @click="startWorkOrder(workOrder)">开始生产</button>
                  <button v-if="isAdmin() && workOrder.status !== 'COMPLETED'" type="button" class="text-button danger-button" :disabled="workOrderBusy" @click="deleteWorkOrder(workOrder)">删除</button>
                </td>
              </tr>
              <tr v-if="workOrders.items.length === 0"><td colspan="8" class="empty-state">暂无工单</td></tr>
            </tbody>
          </table>
        </div>
        <div class="form-actions">
          <button type="button" class="secondary" :disabled="workOrders.page === 0" @click="workOrderPage--; loadWorkOrders()">上一页</button>
          <span>第 {{ workOrders.totalPages === 0 ? 0 : workOrders.page + 1 }} / {{ workOrders.totalPages }} 页，共 {{ workOrders.totalItems }} 条</span>
          <button type="button" class="secondary" :disabled="workOrders.page + 1 >= workOrders.totalPages" @click="workOrderPage++; loadWorkOrders()">下一页</button>
        </div>
        <article v-if="selectedWorkOrder" class="product-form">
          <div class="section-heading"><h3>{{ selectedWorkOrder.workOrderNumber }}</h3><button type="button" class="secondary" @click="selectedWorkOrder = null">关闭</button></div>
          <p>{{ selectedWorkOrder.productName }} · {{ selectedWorkOrder.plannedQuantity }} {{ selectedWorkOrder.unit }} · {{ selectedWorkOrder.completedQuantity }} 已完成 · 剩余 {{ selectedWorkOrder.plannedQuantity - selectedWorkOrder.completedQuantity }}</p>
          <div class="detail-progress">
            <div class="progress-heading">
              <span>生产进度</span>
              <span>{{ progressPercentage(selectedWorkOrder) }}%</span>
            </div>
            <progress :value="progressPercentage(selectedWorkOrder)" max="100" :aria-label="`生产进度 ${progressPercentage(selectedWorkOrder)}%`"></progress>
          </div>
          <p>
            要求完成：{{ selectedWorkOrder.requiredCompletionDate }}
            <span v-if="isOverdue(selectedWorkOrder)" class="overdue-badge">已逾期</span>
            · 创建人：{{ selectedWorkOrder.createdBy }}
          </p>
          <form v-if="!isAdmin() && selectedWorkOrder.status === 'IN_PROGRESS'" class="form-actions" @submit.prevent="reportWorkOrder">
            <label>
              本次报工数量
              <input v-model="reportForm.quantity" type="number" min="1" step="1" required>
            </label>
            <button type="submit" :disabled="reportBusy">{{ reportBusy ? '提交中…' : '提交报工' }}</button>
          </form>
          <div v-if="selectedWorkOrderReports.length > 0" class="table-wrap">
            <table>
              <thead><tr><th>报工数量</th><th>操作人</th><th>时间</th></tr></thead>
              <tbody>
                <tr v-for="report in selectedWorkOrderReports" :key="report.id">
                  <td>{{ report.quantity }}</td>
                  <td>{{ report.reportedBy }}</td>
                  <td>{{ report.reportedAt }}</td>
                </tr>
              </tbody>
            </table>
          </div>
        </article>
      </section>
      </section>
    </div>
  </main>
</template>
