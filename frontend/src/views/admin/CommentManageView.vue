<script setup>
import { onBeforeUnmount, onMounted, ref } from 'vue'
import { Modal, message } from 'ant-design-vue'
import { adminApi } from '@/api'
import { formatDate } from '@/utils/format'
import AdminArticlePreview from '@/components/admin/AdminArticlePreview.vue'

const loading = ref(false)
const rows = ref([])
const keywordManagerOpen = ref(false)
const keywordRules = ref(null)
const keywordRulesEnabled = ref(true)
const keywordRulesBusy = ref(false)
const newKeyword = ref('')
const editingKeywordIndex = ref(null)
const editedKeyword = ref('')
const maxKeywordRules = 100
const maxKeywordLength = 100
const selectedIds = ref([])
const total = ref(0)
const page = ref(1)
const pageSize = 20
const listBody = ref(null)
let listRequest = 0
const status = ref('ALL')
const keyword = ref('')
const selectedComment = ref(null)
const previewId = ref(null)
const articleId = ref(undefined)
const dates = ref(null)
const articleOptions = ref([])
const optionsLoading = ref(false)
let articleSearch
let searchTimer

function searchArticles(keyword = '') {
  clearTimeout(searchTimer)
  articleSearch?.abort()
  optionsLoading.value = true
  searchTimer = setTimeout(async () => {
    const task = new AbortController()
    articleSearch = task
    try {
      const result = await adminApi.articles({ keyword: keyword.trim() || undefined, size: 30 }, { signal: task.signal })
      if (task.signal.aborted) return
      const options = result.items.map(article => ({ value: article.id, label: article.title }))
      const selected = articleOptions.value.find(option => option.value === articleId.value)
      if (selected && !options.some(option => option.value === selected.value)) options.unshift(selected)
      articleOptions.value = options
    } catch { /* HTTP 层已提示 */ } finally {
      if (!task.signal.aborted) optionsLoading.value = false
    }
  }, 200)
}

onBeforeUnmount(() => { clearTimeout(searchTimer); articleSearch?.abort() })
const columns = [
  { title: '作者', key: 'author', dataIndex: 'author', width: 120, ellipsis: true },
  { title: '内容', key: 'content' },
  { title: '所属文章', key: 'article', width: 232 },
  { title: '状态', key: 'status', width: 94 },
  { title: '时间', key: 'time', width: 156 },
  { title: '操作', key: 'actions', width: 252 }
]

const statusOptions = [
  { label: '全部', value: 'ALL' },
  { label: '待审核', value: 'PENDING' },
  { label: '已通过', value: 'APPROVED' },
  { label: '已拒绝', value: 'REJECTED' }
]

const statusMeta = {
  PENDING: { color: 'gold', label: '待审核' },
  APPROVED: { color: 'green', label: '已通过' },
  REJECTED: { color: 'red', label: '已拒绝' }
}

async function load() {
  const request = ++listRequest
  loading.value = true
  try {
    const result = await adminApi.comments({ status: status.value, articleId: articleId.value, keyword: keyword.value || undefined,
      from: dates.value?.[0], to: dates.value?.[1], page: page.value, size: pageSize })
    if (request !== listRequest) return
    const lastPage = Math.max(1, Math.ceil(result.total / pageSize))
    if (page.value > lastPage) {
      page.value = lastPage
      await load()
      return
    }
    rows.value = result.items
    total.value = result.total
    if (listBody.value) listBody.value.scrollTop = 0
  } finally {
    if (request === listRequest) loading.value = false
  }
}

function openKeywordManager() {
  newKeyword.value = ''
  cancelKeywordEdit()
  keywordManagerOpen.value = true
  loadKeywordRules()
}

function closeKeywordManager() {
  if (!keywordRulesBusy.value) keywordManagerOpen.value = false
}

async function loadKeywordRules() {
  keywordRules.value = null
  keywordRulesBusy.value = true
  try {
    const [rules, enabled] = await Promise.all([adminApi.commentKeywordRules(), adminApi.commentKeywordRulesEnabled()])
    keywordRulesEnabled.value = enabled
    keywordRules.value = rules
  } catch { /* HTTP 层提示错误；弹窗内可重试。 */ } finally {
    keywordRulesBusy.value = false
  }
}

function editKeyword(index) {
  editingKeywordIndex.value = index
  editedKeyword.value = keywordRules.value[index]
}

function cancelKeywordEdit() {
  editingKeywordIndex.value = null
  editedKeyword.value = ''
}

async function addKeyword() {
  if (keywordRulesBusy.value || editingKeywordIndex.value !== null || keywordRules.value.length >= maxKeywordRules) return
  const keyword = validateKeyword(newKeyword.value)
  if (keyword && await saveKeywordRules([...keywordRules.value, keyword])) newKeyword.value = ''
}

async function updateKeyword() {
  const index = editingKeywordIndex.value
  if (index === null || keywordRulesBusy.value) return
  const keyword = validateKeyword(editedKeyword.value, index)
  if (!keyword) return
  if (keyword === keywordRules.value[index] || await saveKeywordRules(keywordRules.value.map((rule, i) => i === index ? keyword : rule))) {
    cancelKeywordEdit()
  }
}

async function deleteKeyword(index) {
  if (keywordRulesBusy.value || editingKeywordIndex.value !== null) return
  await saveKeywordRules(keywordRules.value.filter((_, i) => i !== index))
}

function validateKeyword(input, editingIndex = null) {
  const keyword = input.trim()
  if (!keyword || keyword.length > maxKeywordLength || /[\r\n]/.test(keyword)) {
    message.warning(`请输入 1–${maxKeywordLength} 个字符的单行关键词`)
    return null
  }
  if (keywordRules.value.some((rule, index) => index !== editingIndex && rule === keyword)) {
    message.warning('该关键词已存在')
    return null
  }
  return keyword
}

async function saveKeywordRules(rules) {
  keywordRulesBusy.value = true
  try {
    keywordRules.value = await adminApi.saveCommentKeywordRules(rules)
    message.success('评论关键词规则已保存')
    return true
  } catch {
    // HTTP 层已提示，保留当前列表和编辑内容。
    return false
  } finally {
    keywordRulesBusy.value = false
  }
}

async function toggleKeywordRules(enabled) {
  if (keywordRulesBusy.value) return
  keywordRulesBusy.value = true
  try {
    keywordRulesEnabled.value = await adminApi.setCommentKeywordRulesEnabled(enabled)
    message.success(keywordRulesEnabled.value ? '关键词审核已启用' : '关键词审核已暂停')
  } catch { /* HTTP 层提示错误；保留原开关状态。 */ } finally {
    keywordRulesBusy.value = false
  }
}

async function moderateSelected(action) {
  await adminApi.moderateComments(selectedIds.value, action)
  selectedIds.value = []
  message.success('批量审核完成')
  load()
}

async function moderate(record, action) {
  await adminApi.moderateComment(record.id, action)
  message.success(action === 'approve' ? '已通过' : '已拒绝')
  load()
}

function remove(record) {
  Modal.confirm({
    title: '确认删除这条评论？',
    content: record.content.slice(0, 80),
    okText: '删除',
    okButtonProps: { danger: true },
    cancelText: '取消',
    async onOk() {
      await adminApi.deleteComment(record.id)
      message.success('已删除')
      if (rows.value.length === 1 && page.value > 1) page.value -= 1
      load()
    }
  })
}

onMounted(load)
</script>

<template>
  <div class="comment-page admin-list-page">
    <div class="glass toolbar">
      <a-input v-model:value="keyword" placeholder="按评论内容关键词筛选" allow-clear style="width: 220px"
        @press-enter="page = 1; load()" @change="page = 1; load()" />
      <a-button @click="openKeywordManager">关键词管理</a-button>
      <a-button :disabled="!selectedIds.length" @click="moderateSelected('approve')">批量通过</a-button>
      <a-button danger :disabled="!selectedIds.length" @click="moderateSelected('reject')">批量拒绝</a-button>
      <a-select
        v-model:value="status"
        :options="statusOptions"
        style="width: 130px"
        @change="page = 1; load()"
      />
      <a-select v-model:value="articleId" :options="articleOptions" :loading="optionsLoading" :filter-option="false"
        placeholder="搜索并选择文章" aria-label="按所属文章筛选" show-search allow-clear style="width: 215px"
        @dropdown-visible-change="open => { if (open) searchArticles() }" @search="searchArticles" @change="page = 1; load()" />
      <a-range-picker v-model:value="dates" value-format="YYYY-MM-DD" :placeholder="['评论开始日期', '评论结束日期']"
        @change="page = 1; load()" />
      <span class="muted">共 {{ total }} 条评论</span>
    </div>

    <div ref="listBody" class="glass comment-content admin-list-scroll">
      <a-table :columns="columns" :data-source="rows" :loading="loading" :pagination="false"
        :row-selection="{ selectedRowKeys: selectedIds, onChange: keys => selectedIds = keys }"
        row-key="id" size="middle" :scroll="{ x: 1080 }" :locale="{ emptyText: '没有符合条件的评论' }">
        <template #bodyCell="{ column, record }">
          <p v-if="column.key === 'content'" class="comment-excerpt">
            {{ record.content }}
            <a-tag v-if="record.matchedKeyword" color="orange">命中：{{ record.matchedKeyword }}</a-tag>
          </p>
          <div v-else-if="column.key === 'article'" class="article-cell">
            <span :title="record.articleTitle">{{ record.articleTitle || '文章不可用' }}</span>
            <a-button v-if="record.articleTitle" type="link" size="small" @click="previewId = record.articleId">预览</a-button>
          </div>
          <a-tag v-else-if="column.key === 'status'" :color="statusMeta[record.status]?.color">
            {{ statusMeta[record.status]?.label || record.status }}
          </a-tag>
          <time v-else-if="column.key === 'time'" class="muted" :datetime="record.createdAt">
            {{ formatDate(record.createdAt, 'YYYY-MM-DD HH:mm') }}
          </time>
          <div v-else-if="column.key === 'actions'" class="actions">
            <a-button type="link" size="small" @click="selectedComment = record">查看详情</a-button>
            <a-button v-if="record.status !== 'APPROVED'" size="small" type="link" @click="moderate(record, 'approve')">通过</a-button>
            <a-button v-if="record.status !== 'REJECTED'" size="small" type="link" @click="moderate(record, 'reject')">拒绝</a-button>
            <a-button size="small" type="link" danger @click="remove(record)">删除</a-button>
          </div>
        </template>
      </a-table>
    </div>

    <div class="glass admin-list-pager" aria-label="评论分页">
      <span class="muted">共 {{ total }} 条 · 每页 {{ pageSize }} 条</span>
      <a-pagination
        v-model:current="page"
        :total="total"
        :page-size="pageSize"
        :show-size-changer="false"
        :show-less-items="true"
        @change="load"
      />
    </div>

    <a-modal :open="keywordManagerOpen" title="关键词管理" :footer="null" :mask-closable="false"
      :keyboard="!keywordRulesBusy" :closable="!keywordRulesBusy" @cancel="closeKeywordManager">
      <template v-if="keywordRules !== null">
        <div class="keyword-rule-row">
          <span>关键词审核：{{ keywordRulesEnabled ? '已启用' : '已暂停' }}</span>
          <a-switch :checked="keywordRulesEnabled" :disabled="keywordRulesBusy" aria-label="启用关键词审核"
            @change="toggleKeywordRules" />
        </div>
        <p class="muted keyword-rule-note">启用时标记新评论中命中的关键词，评论仍需人工审核。暂停不会清空已有规则。</p>
        <div class="keyword-rule-row">
          <a-input v-model:value="newKeyword" placeholder="输入一个关键词" aria-label="新增关键词"
            :maxlength="maxKeywordLength" :disabled="keywordRulesBusy || editingKeywordIndex !== null || keywordRules.length >= maxKeywordRules"
            @press-enter="addKeyword" />
          <a-button type="primary"
            :disabled="keywordRulesBusy || editingKeywordIndex !== null || !newKeyword.trim() || keywordRules.length >= maxKeywordRules"
            @click="addKeyword">新增</a-button>
        </div>
        <p class="muted keyword-rule-note">{{ keywordRules.length }} / {{ maxKeywordRules }} 个关键词</p>
        <a-list class="keyword-rule-list" size="small" bordered :data-source="keywordRules" :locale="{ emptyText: '暂无关键词' }">
          <template #renderItem="{ item, index }">
            <a-list-item :key="item">
              <a-input v-if="editingKeywordIndex === index" v-model:value="editedKeyword" aria-label="编辑关键词"
                :maxlength="maxKeywordLength" :disabled="keywordRulesBusy" @press-enter="updateKeyword" />
              <span v-else class="keyword-rule-text">{{ item }}</span>
              <template #actions>
                <template v-if="editingKeywordIndex === index">
                  <a-button type="link" size="small" :disabled="keywordRulesBusy || !editedKeyword.trim()" @click="updateKeyword">保存</a-button>
                  <a-button type="link" size="small" :disabled="keywordRulesBusy" @click="cancelKeywordEdit">取消</a-button>
                </template>
                <template v-else>
                  <a-button type="link" size="small" :disabled="keywordRulesBusy || editingKeywordIndex !== null" @click="editKeyword(index)">编辑</a-button>
                  <a-popconfirm title="删除这个关键词？" ok-text="删除" cancel-text="取消"
                    :disabled="keywordRulesBusy || editingKeywordIndex !== null" @confirm="deleteKeyword(index)">
                    <a-button type="link" size="small" danger :disabled="keywordRulesBusy || editingKeywordIndex !== null">删除</a-button>
                  </a-popconfirm>
                </template>
              </template>
            </a-list-item>
          </template>
        </a-list>
      </template>
      <p v-else-if="keywordRulesBusy" role="status">正在加载关键词规则…</p>
      <div v-else class="keyword-rule-row" role="alert">
        <span>关键词规则未能加载。</span>
        <a-button @click="loadKeywordRules">重试</a-button>
      </div>
    </a-modal>

    <a-modal :open="Boolean(selectedComment)" title="评论详情" :footer="null" @cancel="selectedComment = null">
      <div v-if="selectedComment">
        <div class="actions">
          <strong>{{ selectedComment.author }}</strong>
          <a-tag :color="statusMeta[selectedComment.status]?.color">{{ statusMeta[selectedComment.status]?.label }}</a-tag>
          <time class="muted" :datetime="selectedComment.createdAt">{{ formatDate(selectedComment.createdAt, 'YYYY-MM-DD HH:mm') }}</time>
        </div>
        <p class="comment-detail-text">{{ selectedComment.content }}</p>
        <a-button v-if="selectedComment.articleTitle" type="link" size="small" @click="previewId = selectedComment.articleId; selectedComment = null">
          预览文章：{{ selectedComment.articleTitle }}
        </a-button>
      </div>
    </a-modal>
    <AdminArticlePreview :article-id="previewId" @close="previewId = null" />
  </div>
</template>

<style scoped>
.toolbar {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 14px;
  padding: 12px 18px;
  font-size: 13px;
}

.keyword-rule-row { display: flex; align-items: center; justify-content: space-between; gap: 12px; }
.keyword-rule-note { margin: 8px 0 12px; }
.keyword-rule-list { max-height: min(40vh, 320px); overflow-y: auto; }
.keyword-rule-text { min-width: 0; overflow-wrap: anywhere; }

.article-cell { display: flex; align-items: center; gap: 4px; }
.article-cell span { min-width: 0; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.article-cell button { flex: none; }

.comment-content { padding: 8px; }

.comment-excerpt {
  display: -webkit-box;
  -webkit-line-clamp: 2;
  -webkit-box-orient: vertical;
  overflow: hidden;
  overflow-wrap: anywhere;
  white-space: pre-wrap;
  margin: 0;
}

.comment-detail-text {
  max-height: 55vh;
  overflow: auto;
  overflow-wrap: anywhere;
  white-space: pre-wrap;
  padding: 12px 0;
}

.actions {
  display: flex;
  gap: 6px;
  align-items: center;
  flex-wrap: wrap;
}
</style>
